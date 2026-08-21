package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mini.temporal.grpc.EngineGrpc;
import mini.temporal.grpc.StartWorkflowRequest;
import mini.temporal.grpc.StatsRequest;

public final class ClientApp {
  private ClientApp() {}

  public static void main(String[] args) throws Exception {
    String command = args.length > 1 ? args[1] : "load";
    String host = Db.env("ENGINE_HOST", "engine");
    int port = Integer.parseInt(Db.env("ENGINE_PORT", "50051"));
    ManagedChannel channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
    try {
      EngineGrpc.EngineBlockingStub engine = EngineGrpc.newBlockingStub(channel);
      if ("stats".equals(command)) {
        System.out.println(engine.getStats(StatsRequest.newBuilder().build()).getJson());
        return;
      }
      int workflows = Integer.parseInt(arg(args, 2, "100"));
      int activities = Integer.parseInt(arg(args, 3, "3"));
      if ("start".equals(command)) {
        JsonNode before = Jsons.MAPPER.readTree(engine.getStats(StatsRequest.newBuilder().build()).getJson());
        startWorkflows(engine, workflows, activities);
        int targetCompleted = before.path("workflows").path("completed").asInt() + workflows;
        System.out.println(Jsons.write(Jsons.object().put("started", workflows).put("target_completed", targetCompleted)));
        return;
      }
      if ("wait".equals(command)) {
        int targetCompleted = Integer.parseInt(arg(args, 2, "1"));
        long start = System.nanoTime();
        JsonNode stats = waitForCompleted(engine, targetCompleted);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println(Jsons.write(Jsons.object()
            .put("target_completed", targetCompleted)
            .put("elapsed_ms", elapsedMs)
            .put("p50_latency_ms", stats.path("p50_latency_ms").asDouble())
            .put("p95_latency_ms", stats.path("p95_latency_ms").asDouble())
            .put("p99_latency_ms", stats.path("p99_latency_ms").asDouble())
            .put("duplicate_count", stats.path("duplicate_count").asInt())
            .put("dlq", stats.path("activities").path("dlq").asInt())));
        return;
      }
      if ("duplicate".equals(command)) {
        runDuplicate(engine);
        return;
      }
      runLoad(engine, workflows, activities);
    } finally {
      channel.shutdownNow();
    }
  }

  private static void runLoad(EngineGrpc.EngineBlockingStub engine, int workflows, int activities) throws Exception {
    long start = System.nanoTime();
    JsonNode before = Jsons.MAPPER.readTree(engine.getStats(StatsRequest.newBuilder().build()).getJson());
    startWorkflows(engine, workflows, activities);
    JsonNode stats = waitForCompleted(engine, before.path("workflows").path("completed").asInt() + workflows);
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
    double throughput = workflows / Math.max(0.001, elapsedMs / 1000.0);
    System.out.println(Jsons.write(Jsons.object()
        .put("workflows", workflows)
        .put("activities_per_workflow", activities)
        .put("elapsed_ms", elapsedMs)
        .put("workflow_throughput_per_sec", throughput)
            .put("dashboard_activity_throughput_per_sec", stats.path("throughput_per_sec").asDouble())
            .put("p50_latency_ms", stats.path("p50_latency_ms").asDouble())
            .put("p95_latency_ms", stats.path("p95_latency_ms").asDouble())
            .put("p99_latency_ms", stats.path("p99_latency_ms").asDouble())
            .put("duplicate_count", stats.path("duplicate_count").asInt())
            .put("dlq", stats.path("activities").path("dlq").asInt())));
  }

  private static void runDuplicate(EngineGrpc.EngineBlockingStub engine) throws Exception {
    String workerId = engine.registerWorker(mini.temporal.grpc.RegisterWorkerRequest.newBuilder()
        .setWorkerName("duplicate-test-client")
        .build()).getWorkerId();
    String workflowId = "duplicate-test-" + System.nanoTime();
    engine.startWorkflow(StartWorkflowRequest.newBuilder().setWorkflowId(workflowId).setActivityCount(1).build());
    mini.temporal.grpc.PollActivityResponse activity;
    do {
      activity = engine.pollActivity(mini.temporal.grpc.PollActivityRequest.newBuilder().setWorkerId(workerId).build());
      if (!activity.getHasActivity()) Thread.sleep(100);
    } while (!activity.getHasActivity());
    var request = mini.temporal.grpc.CompleteActivityRequest.newBuilder()
        .setWorkerId(workerId)
        .setActivityId(activity.getActivityId())
        .setIdempotencyKey(activity.getIdempotencyKey())
        .setSuccess(true)
        .setResult("ok")
        .build();
    var first = engine.completeActivity(request);
    var second = engine.completeActivity(request);
    Thread.sleep(500);
    JsonNode stats = Jsons.MAPPER.readTree(engine.getStats(StatsRequest.newBuilder().build()).getJson());
    System.out.println(Jsons.write(Jsons.object()
        .put("workflow_id", workflowId)
        .put("activity_id", activity.getActivityId())
        .put("first_accepted", first.getAccepted())
        .put("first_duplicate", first.getDuplicate())
        .put("second_accepted", second.getAccepted())
        .put("second_duplicate", second.getDuplicate())
        .put("duplicate_count", stats.path("duplicate_count").asInt())));
  }

  private static void startWorkflows(EngineGrpc.EngineBlockingStub engine, int workflows, int activities) {
    long start = System.nanoTime();
    for (int i = 0; i < workflows; i++) {
      engine.startWorkflow(StartWorkflowRequest.newBuilder()
          .setWorkflowId("wf-" + start + "-" + i)
          .setActivityCount(activities)
          .build());
    }
  }

  private static JsonNode waitForCompleted(EngineGrpc.EngineBlockingStub engine, int targetCompleted) throws Exception {
    while (true) {
      JsonNode stats = Jsons.MAPPER.readTree(engine.getStats(StatsRequest.newBuilder().build()).getJson());
      if (stats.path("workflows").path("completed").asInt() >= targetCompleted) return stats;
      Thread.sleep(200);
    }
  }

  private static String arg(String[] args, int idx, String fallback) {
    return args.length > idx ? args[idx] : fallback;
  }
}
