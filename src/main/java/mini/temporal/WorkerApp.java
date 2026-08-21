package mini.temporal;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import mini.temporal.grpc.CompleteActivityRequest;
import mini.temporal.grpc.EngineGrpc;
import mini.temporal.grpc.HeartbeatRequest;
import mini.temporal.grpc.PollActivityRequest;
import mini.temporal.grpc.RegisterWorkerRequest;

public final class WorkerApp {
  private WorkerApp() {}

  public static void main(String[] args) throws Exception {
    String host = Db.env("ENGINE_HOST", "localhost");
    int port = Integer.parseInt(Db.env("ENGINE_PORT", "50051"));
    String workerName = Db.env("WORKER_NAME", "worker-" + System.currentTimeMillis());
    int activityMs = Integer.parseInt(Db.env("ACTIVITY_MS", "25"));
    int failPercent = Integer.parseInt(Db.env("FAIL_PERCENT", "0"));
    ManagedChannel channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
    EngineGrpc.EngineBlockingStub engine = EngineGrpc.newBlockingStub(channel);
    String workerId = engine.registerWorker(RegisterWorkerRequest.newBuilder().setWorkerName(workerName).build()).getWorkerId();
    ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor();
    heartbeats.scheduleAtFixedRate(
        () -> engine.heartbeat(HeartbeatRequest.newBuilder().setWorkerId(workerId).build()),
        0, 2, TimeUnit.SECONDS);
    Random random = new Random();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      heartbeats.shutdownNow();
      channel.shutdownNow();
    }));
    while (true) {
      var activity = engine.pollActivity(PollActivityRequest.newBuilder().setWorkerId(workerId).build());
      if (!activity.getHasActivity()) {
        Thread.sleep(50);
        continue;
      }
      Thread.sleep(activityMs);
      boolean success = random.nextInt(100) >= failPercent;
      engine.completeActivity(CompleteActivityRequest.newBuilder()
          .setWorkerId(workerId)
          .setActivityId(activity.getActivityId())
          .setIdempotencyKey(activity.getIdempotencyKey())
          .setSuccess(success)
          .setResult(success ? "ok" : "")
          .setError(success ? "" : "simulated worker failure")
          .build());
    }
  }
}
