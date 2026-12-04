package mini.temporal;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/** Periodically repairs expired leases and advances workflows from their event histories. */
public final class Scheduler implements AutoCloseable {
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Scheduler.class);
  private final Db db;
  private final EventStore events = new EventStore();
  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
  private final int maxAttempts;

  public Scheduler(Db db, int maxAttempts) {
    this.db = db;
    this.maxAttempts = maxAttempts;
  }

  public void start() {
    // Fixed delay prevents overlapping scheduler ticks if a database operation runs slowly.
    executor.scheduleWithFixedDelay(this::tickSafely, 100, 200, TimeUnit.MILLISECONDS);
  }

  private void tickSafely() {
    try {
      expireWorkersAndLeases();
      scheduleReadyWorkflows();
    } catch (Exception e) {
      LOG.warn("scheduler_tick_failed", e);
    }
  }

  private void expireWorkersAndLeases() throws SQLException {
    // Expired worker records are for visibility. Timed-out leases consume attempts just like reported failures.
    try (Connection c = db.get()) {
      try (PreparedStatement ps = c.prepareStatement(
          "UPDATE workers SET status='EXPIRED' WHERE lease_expires_at < now() AND status='ONLINE'")) {
        ps.executeUpdate();
      }
      recoverExpiredActivities(c);
      c.commit();
    }
  }

  private void recoverExpiredActivities(Connection c) throws SQLException {
    List<ExpiredActivity> expired = new ArrayList<>();
    try (PreparedStatement ps = c.prepareStatement("""
        SELECT activity_id, workflow_id, idempotency_key, attempt, max_attempts
        FROM activities
        WHERE status='LEASED' AND lease_expires_at < now()
        ORDER BY lease_expires_at
        LIMIT 500
        FOR UPDATE SKIP LOCKED
        """)) {
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) expired.add(new ExpiredActivity(
            rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5)));
      }
    }
    for (ExpiredActivity activity : expired) {
      String error = "worker lease expired before activity completion";
      lockWorkflow(c, activity.workflowId());
      events.append(c, activity.workflowId(), "ActivityAttemptTimedOut",
          Jsons.object().put("activity_id", activity.activityId())
              .put("attempt", activity.attempt()).put("error", error));
      if (activity.attempt() >= activity.maxAttempts()) {
        try (PreparedStatement ps = c.prepareStatement("""
            UPDATE activities SET status='DLQ', last_error=?, leased_by=NULL,
                lease_expires_at=NULL, updated_at=now() WHERE activity_id=?
            """)) {
          ps.setString(1, error);
          ps.setString(2, activity.activityId());
          ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO dlq(activity_id, workflow_id, idempotency_key, attempts, error)
            VALUES (?, ?, ?, ?, ?) ON CONFLICT (activity_id) DO NOTHING
            """)) {
          ps.setString(1, activity.activityId());
          ps.setString(2, activity.workflowId());
          ps.setString(3, activity.idempotencyKey());
          ps.setInt(4, activity.attempt());
          ps.setString(5, error);
          ps.executeUpdate();
        }
        events.append(c, activity.workflowId(), "WorkflowFailed",
            Jsons.object().put("activity_id", activity.activityId())
                .put("error", error).put("attempt", activity.attempt()));
        try (PreparedStatement ps = c.prepareStatement("""
            UPDATE workflows SET status='FAILED', updated_at=now()
            WHERE workflow_id=? AND status='RUNNING'
            """)) {
          ps.setString(1, activity.workflowId());
          ps.executeUpdate();
        }
      } else {
        long delay = backoffMillis(activity.attempt());
        try (PreparedStatement ps = c.prepareStatement("""
            UPDATE activities SET status='RETRY_WAIT', last_error=?, leased_by=NULL,
                lease_expires_at=NULL,
                next_attempt_at=now() + (? || ' milliseconds')::interval, updated_at=now()
            WHERE activity_id=?
            """)) {
          ps.setString(1, error);
          ps.setLong(2, delay);
          ps.setString(3, activity.activityId());
          ps.executeUpdate();
        }
      }
      increment(c, "failed_attempts");
    }
  }

  private record ExpiredActivity(String activityId, String workflowId, String idempotencyKey,
      int attempt, int maxAttempts) {}

  private void scheduleReadyWorkflows() throws SQLException {
    List<String> workflowIds = new ArrayList<>();
    try (Connection c = db.get();
        PreparedStatement ps = c.prepareStatement(
            "SELECT workflow_id FROM workflows WHERE status='RUNNING' ORDER BY created_at LIMIT 200")) {
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) workflowIds.add(rs.getString(1));
      }
    }
    for (String workflowId : workflowIds) {
      scheduleOne(workflowId);
    }
  }

  private void scheduleOne(String workflowId) throws SQLException {
    try (Connection c = db.get()) {
      // Workflow row lock prevents two scheduler passes advancing the same history at once.
      lockWorkflow(c, workflowId);
      WorkflowState state = WorkflowState.replay(events.load(c, workflowId), Jsons.MAPPER);
      // Terminal workflows never receive more activities.
      if (state.workflowCompleted || state.workflowFailed) {
        c.commit();
        return;
      }
      if (state.allDone()) {
        events.append(c, workflowId, "WorkflowCompleted", Jsons.object());
        try (PreparedStatement ps = c.prepareStatement(
            "UPDATE workflows SET status='COMPLETED', updated_at=now() WHERE workflow_id=?")) {
          ps.setString(1, workflowId);
          ps.executeUpdate();
        }
        increment(c, "completed_workflows");
        c.commit();
        return;
      }
      int next = state.nextToSchedule();
      if (next > 0) {
        String activityId = UUID.randomUUID().toString();
        String idempotencyKey = workflowId + ":activity:" + next;
        ObjectNode input = Jsons.object().put("activity_index", next);
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO activities(activity_id, workflow_id, activity_type, idempotency_key, input, status, max_attempts)
            VALUES (?, ?, 'demo.activity', ?, ?::jsonb, 'SCHEDULED', ?)
            ON CONFLICT (idempotency_key) DO NOTHING
            """)) {
          ps.setString(1, activityId);
          ps.setString(2, workflowId);
          ps.setString(3, idempotencyKey);
          ps.setString(4, input.toString());
          ps.setInt(5, maxAttempts);
          if (ps.executeUpdate() == 1) {
            events.append(c, workflowId, "ActivityScheduled",
                Jsons.object().put("activity_id", activityId).put("activity_index", next).put("idempotency_key", idempotencyKey));
          }
        }
      }
      c.commit();
    }
  }

  static void lockWorkflow(Connection c, String workflowId) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement("SELECT workflow_id FROM workflows WHERE workflow_id=? FOR UPDATE")) {
      ps.setString(1, workflowId);
      ps.executeQuery().close();
    }
  }

  static void increment(Connection c, String metric) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement(
        "UPDATE metrics SET metric_value=metric_value+1 WHERE metric_name=?")) {
      ps.setString(1, metric);
      ps.executeUpdate();
    }
  }

  static long backoffMillis(int attempt) {
    // Exponential delay is capped; random jitter spreads retries from many activities over time.
    long base = Math.min(10_000L, (long) (250 * Math.pow(2, Math.max(0, attempt - 1))));
    long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(1, base / 2) + 1);
    return base + jitter;
  }

  @Override
  public void close() {
    executor.shutdownNow();
    try {
      if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
        LOG.warn("scheduler_shutdown_timeout seconds=5");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
