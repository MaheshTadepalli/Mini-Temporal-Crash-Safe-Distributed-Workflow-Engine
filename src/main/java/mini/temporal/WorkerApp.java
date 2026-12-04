package mini.temporal;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import mini.temporal.grpc.CompleteActivityRequest;
import mini.temporal.grpc.EngineGrpc;
import mini.temporal.grpc.HeartbeatRequest;
import mini.temporal.grpc.PollActivityRequest;
import mini.temporal.grpc.RegisterWorkerRequest;

/** Worker process: register, heartbeat, poll, execute, and report each leased activity. */
public final class WorkerApp {
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(WorkerApp.class);
  private WorkerApp() {}

  public static void main(String[] args) throws Exception {
    String host = Db.env("ENGINE_HOST", "localhost");
    int port = Integer.parseInt(Db.env("ENGINE_PORT", "50051"));
    String workerName = Db.env("WORKER_NAME", "worker-" + System.currentTimeMillis());
    int activityMs = Integer.parseInt(Db.env("ACTIVITY_MS", "25"));
    int failPercent = Integer.parseInt(Db.env("FAIL_PERCENT", "0"));
    String registrationKey = java.util.UUID.randomUUID().toString();
    ManagedChannel channel = EngineSecurity.channel(host, port).build();
    EngineGrpc.EngineBlockingStub engine = EngineSecurity.workerStub(channel);
    String workerId = registerUntilAvailable(engine, workerName, registrationKey);
    Thread workerThread = Thread.currentThread();
    java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean(true);
    AtomicReference<String> activeActivityId = new AtomicReference<>("");
    ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor();
    heartbeats.scheduleWithFixedDelay(
        () -> {
          try {
            boolean accepted = engine.withDeadlineAfter(3, TimeUnit.SECONDS).heartbeat(
                HeartbeatRequest.newBuilder().setWorkerId(workerId)
                    .setActivityId(activeActivityId.get()).build()).getAccepted();
            if (!accepted && activeActivityId.get().isBlank()) {
              try {
                registerUntilAvailable(engine, workerName, registrationKey);
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              }
            }
          } catch (StatusRuntimeException e) {
            // ScheduledExecutor stops future heartbeats if an exception escapes this callback.
            LOG.warn("worker_rpc_unavailable phase=heartbeat status={}", e.getStatus());
          }
        },
        0, 1, TimeUnit.SECONDS);
    ActivityExecutor activityExecutor = new ActivityExecutor();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      // Drain the current activity while heartbeats still renew its lease.
      running.set(false);
      try {
        workerThread.join(TimeUnit.SECONDS.toMillis(25));
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
      heartbeats.shutdownNow();
      channel.shutdown();
      try {
        if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        channel.shutdownNow();
      }
    }));
    while (running.get()) {
      mini.temporal.grpc.PollActivityResponse activity;
      try {
        activity = engine.withDeadlineAfter(3, TimeUnit.SECONDS)
            .pollActivity(PollActivityRequest.newBuilder().setWorkerId(workerId).build());
      } catch (StatusRuntimeException e) {
        // Engine restarts are temporary; retain the worker ID and reconnect on the next RPC.
        LOG.warn("worker_rpc_unavailable phase=poll status={}", e.getStatus());
        Thread.sleep(500);
        continue;
      }
      if (!activity.getHasActivity()) {
        Thread.sleep(50);
        continue;
      }
      activeActivityId.set(activity.getActivityId());
      boolean success;
      String result = "";
      String error = "";
      try {
        result = activityExecutor.execute(activity.getInput(), activity.getIdempotencyKey(), activityMs, failPercent);
        success = true;
      } catch (Exception e) {
        // Reporting failure lets the engine schedule a retry with backoff or move it to the DLQ.
        success = false;
        error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
      }
      try {
        engine.withDeadlineAfter(3, TimeUnit.SECONDS).completeActivity(CompleteActivityRequest.newBuilder()
          .setWorkerId(workerId)
          .setActivityId(activity.getActivityId())
          .setIdempotencyKey(activity.getIdempotencyKey())
          .setSuccess(success)
          .setResult(result)
          .setError(error)
          .build());
      } catch (StatusRuntimeException e) {
        // If completion could not reach the engine, its lease expires and redelivery uses the same key.
        LOG.warn("worker_rpc_unavailable phase=complete_recovery_by_lease status={}", e.getStatus());
      } finally {
        activeActivityId.compareAndSet(activity.getActivityId(), "");
      }
    }
  }

  /** Keep retrying startup registration so workers can start before or during engine recovery. */
  private static String registerUntilAvailable(EngineGrpc.EngineBlockingStub engine, String workerName, String registrationKey)
      throws InterruptedException {
    while (true) {
      try {
        return engine.withDeadlineAfter(3, TimeUnit.SECONDS).registerWorker(RegisterWorkerRequest.newBuilder()
            .setWorkerName(workerName).setRegistrationKey(registrationKey).build()).getWorkerId();
      } catch (StatusRuntimeException e) {
        LOG.warn("worker_rpc_unavailable phase=register status={}", e.getStatus());
        Thread.sleep(500);
      }
    }
  }
}
