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
import java.util.concurrent.TimeUnit;

public final class Scheduler implements AutoCloseable {
  private final Db db;
  private final EventStore events = new EventStore();
  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
  private final int maxAttempts;

  public Scheduler(Db db, int maxAttempts) {
    this.db = db;
    this.maxAttempts = maxAttempts;
  }

  public void start() {
    executor.scheduleWithFixedDelay(this::tickSafely, 100, 200, TimeUnit.MILLISECONDS);
  }

  private void tickSafely() {
    try {
      expireWorkersAndLeases();
      scheduleReadyWorkflows();
    } catch (Exception e) {
      e.printStackTrace();
    }
  }

  private void expireWorkersAndLeases() throws SQLException {
    try (Connection c = db.get()) {
      try (PreparedStatement ps = c.prepareStatement(
          "UPDATE workers SET status='EXPIRED' WHERE lease_expires_at < now() AND status='ONLINE'")) {
        ps.executeUpdate();
      }
      try (PreparedStatement ps = c.prepareStatement("""
          UPDATE activities
          SET status='SCHEDULED', leased_by=NULL, lease_expires_at=NULL, updated_at=now()
          WHERE status='LEASED' AND lease_expires_at < now()
          """)) {
        ps.executeUpdate();
      }
      c.commit();
    }
  }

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
      lockWorkflow(c, workflowId);
      WorkflowState state = WorkflowState.replay(events.load(c, workflowId), Jsons.MAPPER);
      if (state.workflowCompleted) {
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
    long base = Math.min(10_000L, (long) (250 * Math.pow(2, Math.max(0, attempt - 1))));
    long jitter = Math.abs(UUID.randomUUID().getLeastSignificantBits() % Math.max(1, base / 2));
    return base + jitter;
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }
}
