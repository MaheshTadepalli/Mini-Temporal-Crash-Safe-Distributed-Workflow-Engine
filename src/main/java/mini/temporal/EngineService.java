package mini.temporal;

import io.grpc.stub.StreamObserver;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import mini.temporal.grpc.CompleteActivityRequest;
import mini.temporal.grpc.CompleteActivityResponse;
import mini.temporal.grpc.EngineGrpc;
import mini.temporal.grpc.HeartbeatRequest;
import mini.temporal.grpc.HeartbeatResponse;
import mini.temporal.grpc.PollActivityRequest;
import mini.temporal.grpc.PollActivityResponse;
import mini.temporal.grpc.RegisterWorkerRequest;
import mini.temporal.grpc.RegisterWorkerResponse;
import mini.temporal.grpc.StartWorkflowRequest;
import mini.temporal.grpc.StartWorkflowResponse;
import mini.temporal.grpc.StatsRequest;
import mini.temporal.grpc.StatsResponse;

public final class EngineService extends EngineGrpc.EngineImplBase {
  private final Db db;
  private final EventStore events = new EventStore();
  private final int workerLeaseSeconds;
  private final int activityLeaseSeconds;

  public EngineService(Db db, int workerLeaseSeconds, int activityLeaseSeconds) {
    this.db = db;
    this.workerLeaseSeconds = workerLeaseSeconds;
    this.activityLeaseSeconds = activityLeaseSeconds;
  }

  @Override
  public void registerWorker(RegisterWorkerRequest req, StreamObserver<RegisterWorkerResponse> out) {
    try (Connection c = db.get()) {
      String workerId = UUID.randomUUID().toString();
      try (PreparedStatement ps = c.prepareStatement("""
          INSERT INTO workers(worker_id, worker_name, status, lease_expires_at)
          VALUES (?, ?, 'ONLINE', now() + (? || ' seconds')::interval)
          """)) {
        ps.setString(1, workerId);
        ps.setString(2, req.getWorkerName());
        ps.setInt(3, workerLeaseSeconds);
        ps.executeUpdate();
      }
      c.commit();
      out.onNext(RegisterWorkerResponse.newBuilder().setWorkerId(workerId).setLeaseSeconds(workerLeaseSeconds).build());
      out.onCompleted();
    } catch (Exception e) {
      out.onError(e);
    }
  }

  @Override
  public void heartbeat(HeartbeatRequest req, StreamObserver<HeartbeatResponse> out) {
    try (Connection c = db.get();
        PreparedStatement ps = c.prepareStatement("""
            UPDATE workers SET status='ONLINE', last_heartbeat_at=now(), lease_expires_at=now() + (? || ' seconds')::interval
            WHERE worker_id=?
            """)) {
      ps.setInt(1, workerLeaseSeconds);
      ps.setString(2, req.getWorkerId());
      boolean ok = ps.executeUpdate() == 1;
      c.commit();
      out.onNext(HeartbeatResponse.newBuilder().setAccepted(ok).build());
      out.onCompleted();
    } catch (Exception e) {
      out.onError(e);
    }
  }

  @Override
  public void startWorkflow(StartWorkflowRequest req, StreamObserver<StartWorkflowResponse> out) {
    String workflowId = req.getWorkflowId().isBlank() ? UUID.randomUUID().toString() : req.getWorkflowId();
    try (Connection c = db.get()) {
      boolean created;
      try (PreparedStatement ps = c.prepareStatement("""
          INSERT INTO workflows(workflow_id, workflow_type, status, activity_count)
          VALUES (?, 'demo', 'RUNNING', ?)
          ON CONFLICT (workflow_id) DO NOTHING
          """)) {
        ps.setString(1, workflowId);
        ps.setInt(2, Math.max(1, req.getActivityCount()));
        created = ps.executeUpdate() == 1;
      }
      if (created) {
        events.append(c, workflowId, "WorkflowStarted",
            Jsons.object().put("workflow_id", workflowId).put("activity_count", Math.max(1, req.getActivityCount())));
        Scheduler.increment(c, "started_workflows");
      }
      c.commit();
      out.onNext(StartWorkflowResponse.newBuilder().setWorkflowId(workflowId).setCreated(created).build());
      out.onCompleted();
    } catch (Exception e) {
      out.onError(e);
    }
  }

  @Override
  public void pollActivity(PollActivityRequest req, StreamObserver<PollActivityResponse> out) {
    try (Connection c = db.get()) {
      String sql = """
          SELECT activity_id, workflow_id, activity_type, idempotency_key, attempt, input::text
          FROM activities
          WHERE (status='SCHEDULED' OR (status='RETRY_WAIT' AND next_attempt_at <= now()))
          ORDER BY next_attempt_at, created_at
          LIMIT 1
          FOR UPDATE SKIP LOCKED
          """;
      try (PreparedStatement ps = c.prepareStatement(sql);
          ResultSet rs = ps.executeQuery()) {
        if (!rs.next()) {
          c.commit();
          out.onNext(PollActivityResponse.newBuilder().setHasActivity(false).build());
          out.onCompleted();
          return;
        }
        String activityId = rs.getString(1);
        int nextAttempt = rs.getInt(5) + 1;
        try (PreparedStatement upd = c.prepareStatement("""
            UPDATE activities
            SET status='LEASED', leased_by=?, lease_expires_at=now() + (? || ' seconds')::interval,
                attempt=attempt+1, updated_at=now()
            WHERE activity_id=?
            """)) {
          upd.setString(1, req.getWorkerId());
          upd.setInt(2, activityLeaseSeconds);
          upd.setString(3, activityId);
          upd.executeUpdate();
        }
        try (PreparedStatement attempt = c.prepareStatement("""
            INSERT INTO activity_attempt_events(activity_id, worker_id, attempt) VALUES (?, ?, ?)
            """)) {
          attempt.setString(1, activityId);
          attempt.setString(2, req.getWorkerId());
          attempt.setInt(3, nextAttempt);
          attempt.executeUpdate();
        }
        PollActivityResponse resp = PollActivityResponse.newBuilder()
            .setHasActivity(true)
            .setActivityId(activityId)
            .setWorkflowId(rs.getString(2))
            .setActivityType(rs.getString(3))
            .setIdempotencyKey(rs.getString(4))
            .setAttempt(nextAttempt)
            .setInput(rs.getString(6))
            .build();
        c.commit();
        out.onNext(resp);
        out.onCompleted();
      }
    } catch (Exception e) {
      out.onError(e);
    }
  }

  @Override
  public void completeActivity(CompleteActivityRequest req, StreamObserver<CompleteActivityResponse> out) {
    try (Connection c = db.get()) {
      CompletionResult result = complete(c, req);
      c.commit();
      out.onNext(CompleteActivityResponse.newBuilder().setAccepted(result.accepted).setDuplicate(result.duplicate).build());
      out.onCompleted();
    } catch (Exception e) {
      out.onError(e);
    }
  }

  private CompletionResult complete(Connection c, CompleteActivityRequest req) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement("""
        SELECT workflow_id, attempt, max_attempts, input->>'activity_index', status, leased_by
        FROM activities WHERE activity_id=? FOR UPDATE
        """)) {
      ps.setString(1, req.getActivityId());
      try (ResultSet rs = ps.executeQuery()) {
        if (!rs.next()) return new CompletionResult(false, false);
        String workflowId = rs.getString(1);
        int attempt = rs.getInt(2);
        int maxAttempts = rs.getInt(3);
        int activityIndex = Integer.parseInt(rs.getString(4));
        String status = rs.getString(5);
        String leasedBy = rs.getString(6);
        if ("COMPLETED".equals(status)) {
          recordDuplicate(c, req);
          return new CompletionResult(true, true);
        }
        if (!"LEASED".equals(status) || !req.getWorkerId().equals(leasedBy)) {
          recordDuplicate(c, req);
          return new CompletionResult(false, true);
        }
        if (req.getSuccess()) {
          try (PreparedStatement side = c.prepareStatement("""
              INSERT INTO activity_side_effects(idempotency_key, activity_id, worker_id)
              VALUES (?, ?, ?) ON CONFLICT (idempotency_key) DO NOTHING
              """)) {
            side.setString(1, req.getIdempotencyKey());
            side.setString(2, req.getActivityId());
            side.setString(3, req.getWorkerId());
            if (side.executeUpdate() == 0) {
              recordDuplicate(c, req);
              return new CompletionResult(true, true);
            }
          }
          try (PreparedStatement upd = c.prepareStatement("""
              UPDATE activities SET status='COMPLETED', leased_by=NULL, lease_expires_at=NULL, updated_at=now()
              WHERE activity_id=?
              """)) {
            upd.setString(1, req.getActivityId());
            upd.executeUpdate();
          }
          Scheduler.lockWorkflow(c, workflowId);
          events.append(c, workflowId, "ActivityCompleted",
              Jsons.object().put("activity_id", req.getActivityId()).put("activity_index", activityIndex));
          Scheduler.increment(c, "completed_activities");
          return new CompletionResult(true, false);
        }
        Scheduler.increment(c, "failed_attempts");
        if (attempt >= maxAttempts) {
          try (PreparedStatement upd = c.prepareStatement("""
              UPDATE activities SET status='DLQ', last_error=?, leased_by=NULL, lease_expires_at=NULL, updated_at=now()
              WHERE activity_id=?
              """)) {
            upd.setString(1, req.getError());
            upd.setString(2, req.getActivityId());
            upd.executeUpdate();
          }
          try (PreparedStatement dlq = c.prepareStatement("""
              INSERT INTO dlq(activity_id, workflow_id, idempotency_key, attempts, error)
              VALUES (?, ?, ?, ?, ?)
              """)) {
            dlq.setString(1, req.getActivityId());
            dlq.setString(2, workflowId);
            dlq.setString(3, req.getIdempotencyKey());
            dlq.setInt(4, attempt);
            dlq.setString(5, req.getError());
            dlq.executeUpdate();
          }
        } else {
          long backoff = Scheduler.backoffMillis(attempt);
          try (PreparedStatement upd = c.prepareStatement("""
              UPDATE activities
              SET status='RETRY_WAIT', last_error=?, leased_by=NULL, lease_expires_at=NULL,
                  next_attempt_at=now() + (? || ' milliseconds')::interval, updated_at=now()
              WHERE activity_id=?
              """)) {
            upd.setString(1, req.getError());
            upd.setLong(2, backoff);
            upd.setString(3, req.getActivityId());
            upd.executeUpdate();
          }
        }
        return new CompletionResult(true, false);
      }
    }
  }

  private void recordDuplicate(Connection c, CompleteActivityRequest req) throws SQLException {
    try (PreparedStatement ps = c.prepareStatement("""
        INSERT INTO duplicate_completions(activity_id, idempotency_key, worker_id) VALUES (?, ?, ?)
        """)) {
      ps.setString(1, req.getActivityId());
      ps.setString(2, req.getIdempotencyKey());
      ps.setString(3, req.getWorkerId());
      ps.executeUpdate();
    }
    Scheduler.increment(c, "duplicate_completions");
  }

  @Override
  public void getStats(StatsRequest req, StreamObserver<StatsResponse> out) {
    try {
      out.onNext(StatsResponse.newBuilder().setJson(Stats.collect(db)).build());
      out.onCompleted();
    } catch (Exception e) {
      out.onError(e);
    }
  }

  private record CompletionResult(boolean accepted, boolean duplicate) {}
}
