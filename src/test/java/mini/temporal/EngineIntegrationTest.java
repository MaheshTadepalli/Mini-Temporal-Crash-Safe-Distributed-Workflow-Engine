package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.grpc.stub.StreamObserver;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;
import java.util.function.Consumer;
import mini.temporal.grpc.CompleteActivityRequest;
import mini.temporal.grpc.CompleteActivityResponse;
import mini.temporal.grpc.HeartbeatRequest;
import mini.temporal.grpc.HeartbeatResponse;
import mini.temporal.grpc.PollActivityRequest;
import mini.temporal.grpc.PollActivityResponse;
import mini.temporal.grpc.RegisterWorkerRequest;
import mini.temporal.grpc.RegisterWorkerResponse;
import mini.temporal.grpc.StartWorkflowRequest;
import mini.temporal.grpc.StartWorkflowResponse;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** Database-backed API tests; CI runs them against its PostgreSQL service. */
class EngineIntegrationTest {
  @Test
  void duplicateCompletionIsSafeAndWorkflowCompletes() throws Exception {
    Assumptions.assumeTrue(System.getenv("DATABASE_URL") != null,
        "set DATABASE_URL to run PostgreSQL integration tests");
    try (Db db = new Db()) {
      db.migrate();
      String workflowId = "it-success-" + UUID.randomUUID();
      String registrationKey = UUID.randomUUID().toString();
      EngineService engine = new EngineService(db, 10, 5);
      Scheduler scheduler = new Scheduler(db, 3);
      Scheduler secondScheduler = new Scheduler(db, 3);
      scheduler.start();
      secondScheduler.start();
      try {
        RegisterWorkerResponse worker = call(out -> engine.registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName("integration-worker").setRegistrationKey(registrationKey).build(), out));
        RegisterWorkerResponse retriedRegistration = call(out -> engine.registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName("integration-worker").setRegistrationKey(registrationKey).build(), out));
        assertEquals(worker.getWorkerId(), retriedRegistration.getWorkerId());
        StartWorkflowResponse started = call(out -> engine.startWorkflow(StartWorkflowRequest.newBuilder()
            .setWorkflowId(workflowId).setActivityCount(1).build(), out));
        assertTrue(started.getCreated());
        assertFalse(EngineIntegrationTest.<StartWorkflowResponse>call(out -> engine.startWorkflow(StartWorkflowRequest.newBuilder()
            .setWorkflowId(workflowId).setActivityCount(1).build(), out)).getCreated());

        PollActivityResponse activity = pollUntilReady(engine, worker.getWorkerId());
        CompleteActivityRequest request = CompleteActivityRequest.newBuilder()
            .setWorkerId(worker.getWorkerId()).setActivityId(activity.getActivityId())
            .setIdempotencyKey(activity.getIdempotencyKey()).setSuccess(true).setResult("ok").build();
        CompleteActivityResponse first = call(out -> engine.completeActivity(request, out));
        CompleteActivityResponse duplicate = call(out -> engine.completeActivity(request, out));
        assertTrue(first.getAccepted());
        assertFalse(first.getDuplicate());
        assertTrue(duplicate.getAccepted());
        assertTrue(duplicate.getDuplicate());
        waitForWorkflow(db, workflowId, "COMPLETED");
        assertEquals(5, countEvents(db, workflowId));
        assertEquals("ok", activityResult(db, workflowId));
      } finally {
        scheduler.close();
        secondScheduler.close();
        deleteWorkflow(db, workflowId);
      }
    }
  }

  @Test
  void exhaustedActivityAttemptsFailWorkflowAndWriteDlq() throws Exception {
    Assumptions.assumeTrue(System.getenv("DATABASE_URL") != null,
        "set DATABASE_URL to run PostgreSQL integration tests");
    try (Db db = new Db()) {
      db.migrate();
      String workflowId = "it-dlq-" + UUID.randomUUID();
      String registrationKey = UUID.randomUUID().toString();
      EngineService engine = new EngineService(db, 10, 5);
      Scheduler scheduler = new Scheduler(db, 2);
      scheduler.start();
      try {
        RegisterWorkerResponse worker = call(out -> engine.registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName("integration-dlq-worker").setRegistrationKey(registrationKey).build(), out));
        EngineIntegrationTest.<StartWorkflowResponse>call(out -> engine.startWorkflow(StartWorkflowRequest.newBuilder()
            .setWorkflowId(workflowId).setActivityCount(1).build(), out));

        for (int attempt = 1; attempt <= 2; attempt++) {
          PollActivityResponse activity = pollUntilReady(engine, worker.getWorkerId());
          assertEquals(attempt, activity.getAttempt(), "worker should receive the expected retry attempt");
          CompleteActivityRequest failed = CompleteActivityRequest.newBuilder()
              .setWorkerId(worker.getWorkerId()).setActivityId(activity.getActivityId())
              .setIdempotencyKey(activity.getIdempotencyKey()).setSuccess(false).setError("integration failure").build();
          CompleteActivityResponse response = EngineIntegrationTest.<CompleteActivityResponse>call(
              out -> engine.completeActivity(failed, out));
          assertTrue(response.getAccepted());
          assertFalse(response.getDuplicate());
        }
        waitForWorkflow(db, workflowId, "FAILED");
        assertEquals(1, countDlq(db, workflowId));
        assertEquals(7, countEvents(db, workflowId));
      } finally {
        scheduler.close();
        deleteWorkflow(db, workflowId);
      }
    }
  }

  @Test
  void repeatedlyExpiredLeasesUseAttemptsAndEventuallyFailWorkflow() throws Exception {
    Assumptions.assumeTrue(System.getenv("DATABASE_URL") != null,
        "set DATABASE_URL to run PostgreSQL integration tests");
    try (Db db = new Db()) {
      db.migrate();
      String workflowId = "it-crash-dlq-" + UUID.randomUUID();
      EngineService engine = new EngineService(db, 10, 5);
      Scheduler scheduler = new Scheduler(db, 2);
      scheduler.start();
      try {
        RegisterWorkerResponse worker = call(out -> engine.registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName("integration-crash-worker").setRegistrationKey(UUID.randomUUID().toString()).build(), out));
        EngineIntegrationTest.<StartWorkflowResponse>call(out -> engine.startWorkflow(StartWorkflowRequest.newBuilder()
            .setWorkflowId(workflowId).setActivityCount(1).build(), out));

        PollActivityResponse first = pollUntilReady(engine, worker.getWorkerId());
        assertEquals(1, first.getAttempt());
        expireLease(db, first.getActivityId());
        PollActivityResponse second = pollUntilReady(engine, worker.getWorkerId());
        assertEquals(2, second.getAttempt());
        expireLease(db, second.getActivityId());

        waitForWorkflow(db, workflowId, "FAILED");
        assertEquals(1, countDlq(db, workflowId));
        assertEquals(7, countEvents(db, workflowId));
        assertEquals("DLQ", activityStatus(db, workflowId));
        assertEquals(2, dlqAttempts(db, workflowId));
      } finally {
        scheduler.close();
        deleteWorkflow(db, workflowId);
      }
    }
  }

  @Test
  void workerHeartbeatRenewsItsActiveActivityLease() throws Exception {
    Assumptions.assumeTrue(System.getenv("DATABASE_URL") != null,
        "set DATABASE_URL to run PostgreSQL integration tests");
    try (Db db = new Db()) {
      db.migrate();
      String workflowId = "it-heartbeat-" + UUID.randomUUID();
      EngineService engine = new EngineService(db, 10, 5);
      Scheduler scheduler = new Scheduler(db, 3);
      scheduler.start();
      try {
        RegisterWorkerResponse worker = call(out -> engine.registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName("integration-heartbeat-worker").setRegistrationKey(UUID.randomUUID().toString()).build(), out));
        EngineIntegrationTest.<StartWorkflowResponse>call(out -> engine.startWorkflow(StartWorkflowRequest.newBuilder()
            .setWorkflowId(workflowId).setActivityCount(1).build(), out));
        PollActivityResponse activity = pollUntilReady(engine, worker.getWorkerId());
        HeartbeatResponse response = call(out -> engine.heartbeat(HeartbeatRequest.newBuilder()
            .setWorkerId(worker.getWorkerId()).setActivityId(activity.getActivityId()).build(), out));
        assertTrue(response.getAccepted());
        assertTrue(activityLeaseHasAtLeast(db, activity.getActivityId(), 3));
      } finally {
        scheduler.close();
        deleteWorkflow(db, workflowId);
      }
    }
  }

  private static PollActivityResponse pollUntilReady(EngineService engine, String workerId) throws Exception {
    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      PollActivityResponse response = call(out -> engine.pollActivity(
          PollActivityRequest.newBuilder().setWorkerId(workerId).build(), out));
      if (response.getHasActivity()) return response;
      Thread.sleep(50);
    }
    throw new AssertionError("activity was not scheduled within 10 seconds");
  }

  private static void waitForWorkflow(Db db, String workflowId, String expected) throws Exception {
    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(
          "SELECT status FROM workflows WHERE workflow_id=?")) {
        ps.setString(1, workflowId);
        try (ResultSet rs = ps.executeQuery()) {
          if (rs.next() && expected.equals(rs.getString(1))) return;
        }
      }
      Thread.sleep(50);
    }
    throw new AssertionError("workflow did not reach status " + expected + "; state=" + workflowDebug(db, workflowId));
  }

  private static String workflowDebug(Db db, String workflowId) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement("""
        SELECT w.status, a.status, a.attempt, a.max_attempts,
          (SELECT count(*) FROM dlq d WHERE d.workflow_id=w.workflow_id),
          (SELECT string_agg(event_type, ',') FROM workflow_events e WHERE e.workflow_id=w.workflow_id)
        FROM workflows w JOIN activities a ON a.workflow_id=w.workflow_id WHERE w.workflow_id=?
        """)) {
      ps.setString(1, workflowId);
      try (ResultSet rs = ps.executeQuery()) {
        return rs.next() ? rs.getString(1) + "/" + rs.getString(2) + " attempt=" + rs.getInt(3)
            + " max=" + rs.getInt(4) + " dlq=" + rs.getInt(5) + " events=" + rs.getString(6) : "missing";
      }
    }
  }

  private static int countEvents(Db db, String workflowId) throws Exception {
    return count(db, "SELECT count(*) FROM workflow_events WHERE workflow_id=?", workflowId);
  }

  private static void expireLease(Db db, String activityId) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(
        "UPDATE activities SET lease_expires_at=now()-interval '1 second' WHERE activity_id=? AND status='LEASED'")) {
      ps.setString(1, activityId);
      assertEquals(1, ps.executeUpdate());
      c.commit();
    }
  }

  private static String activityStatus(Db db, String workflowId) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(
        "SELECT status FROM activities WHERE workflow_id=?")) {
      ps.setString(1, workflowId);
      try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getString(1); }
    }
  }

  private static int dlqAttempts(Db db, String workflowId) throws Exception {
    return count(db, "SELECT attempts FROM dlq WHERE workflow_id=?", workflowId);
  }

  private static boolean activityLeaseHasAtLeast(Db db, String activityId, int seconds) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(
        "SELECT lease_expires_at > now() + (? || ' seconds')::interval FROM activities WHERE activity_id=?")) {
      ps.setInt(1, seconds);
      ps.setString(2, activityId);
      try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getBoolean(1); }
    }
  }

  private static int countDlq(Db db, String workflowId) throws Exception {
    return count(db, "SELECT count(*) FROM dlq WHERE workflow_id=?", workflowId);
  }

  private static String activityResult(Db db, String workflowId) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(
        "SELECT result FROM activities WHERE workflow_id=?")) {
      ps.setString(1, workflowId);
      try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getString(1); }
    }
  }

  private static int count(Db db, String sql, String id) throws Exception {
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setString(1, id);
      try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
    }
  }

  private static void deleteWorkflow(Db db, String workflowId) throws Exception {
    try (Connection c = db.get()) {
      try (PreparedStatement ps = c.prepareStatement("""
          DELETE FROM duplicate_completions WHERE activity_id IN
          (SELECT activity_id FROM activities WHERE workflow_id=?)
          """)) { ps.setString(1, workflowId); ps.executeUpdate(); }
      try (PreparedStatement ps = c.prepareStatement("""
          DELETE FROM activity_attempt_events WHERE activity_id IN
          (SELECT activity_id FROM activities WHERE workflow_id=?)
          """)) { ps.setString(1, workflowId); ps.executeUpdate(); }
      try (PreparedStatement ps = c.prepareStatement("""
          DELETE FROM activity_side_effects WHERE activity_id IN
          (SELECT activity_id FROM activities WHERE workflow_id=?)
          """)) { ps.setString(1, workflowId); ps.executeUpdate(); }
      try (PreparedStatement ps = c.prepareStatement("DELETE FROM dlq WHERE workflow_id=?")) {
        ps.setString(1, workflowId); ps.executeUpdate();
      }
      try (PreparedStatement ps = c.prepareStatement("DELETE FROM workflows WHERE workflow_id=?")) {
        ps.setString(1, workflowId); ps.executeUpdate();
      }
      c.commit();
    }
  }

  private static <T> T call(Consumer<StreamObserver<T>> invocation) {
    Object[] value = new Object[1];
    Throwable[] failure = new Throwable[1];
    invocation.accept(new StreamObserver<>() {
      @Override public void onNext(T response) { value[0] = response; }
      @Override public void onError(Throwable error) { failure[0] = error; }
      @Override public void onCompleted() { }
    });
    if (failure[0] != null) throw new AssertionError("gRPC service call failed", failure[0]);
    @SuppressWarnings("unchecked") T response = (T) value[0];
    return response;
  }
}
