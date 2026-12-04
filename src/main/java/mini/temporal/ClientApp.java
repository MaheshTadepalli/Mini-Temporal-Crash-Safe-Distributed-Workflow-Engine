package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;
import io.grpc.ManagedChannel;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import mini.temporal.grpc.EngineGrpc;
import mini.temporal.grpc.StartWorkflowRequest;
import mini.temporal.grpc.StatsRequest;

/** Command-line client used by humans and test scripts to start, load, wait, and inspect workflows. */
public final class ClientApp {
  private ClientApp() {}

  public static void main(String[] args) throws Exception {
    String command = args.length > 1 ? args[1] : "load";
    String host = Db.env("ENGINE_HOST", "engine");
    int port = Integer.parseInt(Db.env("ENGINE_PORT", "50051"));
    ManagedChannel channel = EngineSecurity.channel(host, port).build();
    try {
      EngineGrpc.EngineBlockingStub engine = EngineSecurity.operatorStub(channel);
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
        runDuplicate(EngineSecurity.workerStub(channel), engine);
        return;
      }
      runLoad(engine, workflows, activities);
    } finally {
      channel.shutdownNow();
    }
  }

  private static void runLoad(EngineGrpc.EngineBlockingStub engine, int workflows, int activities) throws Exception {
    // Measure wall-clock completion and report workflow latency/throughput plus dashboard counters.
    long start = System.nanoTime();
    JsonNode before = Jsons.MAPPER.readTree(engine.getStats(StatsRequest.newBuilder().build()).getJson());
    List<String> workflowIds = startWorkflows(engine, workflows, activities);
    JsonNode stats = waitForCompleted(engine, before.path("workflows").path("completed").asInt() + workflows);
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
    double elapsedSeconds = Math.max(0.001, elapsedMs / 1000.0);
    double throughput = workflows / elapsedSeconds;
    double[] batchLatency;
    try (Db db = new Db()) {
      batchLatency = latencyPercentiles(db, workflowIds);
    }
    System.out.println(Jsons.write(Jsons.object()
        .put("workflows", workflows)
        .put("activities_per_workflow", activities)
        .put("elapsed_ms", elapsedMs)
        .put("workflow_throughput_per_sec", throughput)
        .put("activity_throughput_per_sec", workflows * activities / elapsedSeconds)
        // Percentiles are limited to this batch, so old workflows do not skew a new load run.
        .put("p50_latency_ms", batchLatency[0])
        .put("p95_latency_ms", batchLatency[1])
        .put("p99_latency_ms", batchLatency[2])
        // Report changes from this batch; previous test runs remain stored in PostgreSQL.
        .put("duplicate_count", stats.path("duplicate_count").asInt() - before.path("duplicate_count").asInt())
        .put("dlq", stats.path("activities").path("dlq").asInt()
            - before.path("activities").path("dlq").asInt())));
  }

  private static void runDuplicate(EngineGrpc.EngineBlockingStub worker, EngineGrpc.EngineBlockingStub operator) throws Exception {
    String workerId = worker.registerWorker(mini.temporal.grpc.RegisterWorkerRequest.newBuilder()
        .setWorkerName("duplicate-test-client")
        .build()).getWorkerId();
    String workflowId = "duplicate-test-" + System.nanoTime();
    operator.startWorkflow(StartWorkflowRequest.newBuilder().setWorkflowId(workflowId).setActivityCount(1).build());
    mini.temporal.grpc.PollActivityResponse activity;
    do {
      activity = worker.pollActivity(mini.temporal.grpc.PollActivityRequest.newBuilder().setWorkerId(workerId).build());
      if (!activity.getHasActivity()) Thread.sleep(100);
    } while (!activity.getHasActivity());
    var request = mini.temporal.grpc.CompleteActivityRequest.newBuilder()
        .setWorkerId(workerId)
        .setActivityId(activity.getActivityId())
        .setIdempotencyKey(activity.getIdempotencyKey())
        .setSuccess(true)
        .setResult("ok")
        .build();
    var first = worker.completeActivity(request);
    var second = worker.completeActivity(request);
    Thread.sleep(500);
    JsonNode stats = Jsons.MAPPER.readTree(operator.getStats(StatsRequest.newBuilder().build()).getJson());
    System.out.println(Jsons.write(Jsons.object()
        .put("workflow_id", workflowId)
        .put("activity_id", activity.getActivityId())
        .put("first_accepted", first.getAccepted())
        .put("first_duplicate", first.getDuplicate())
        .put("second_accepted", second.getAccepted())
        .put("second_duplicate", second.getDuplicate())
        .put("duplicate_count", stats.path("duplicate_count").asInt())));
  }

  private static List<String> startWorkflows(EngineGrpc.EngineBlockingStub engine, int workflows, int activities) {
    long start = System.nanoTime();
    List<String> ids = new ArrayList<>(workflows);
    for (int i = 0; i < workflows; i++) {
      String workflowId = "wf-" + start + "-" + i;
      engine.startWorkflow(StartWorkflowRequest.newBuilder()
          .setWorkflowId(workflowId)
          .setActivityCount(activities)
          .build());
      ids.add(workflowId);
    }
    return ids;
  }

  /** Read percentile latency for only the workflows created by the current load command. */
  private static double[] latencyPercentiles(Db db, List<String> workflowIds) throws Exception {
    String sql = """
        SELECT percentile_cont(0.50) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (updated_at-created_at))*1000),
               percentile_cont(0.95) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (updated_at-created_at))*1000),
               percentile_cont(0.99) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (updated_at-created_at))*1000)
        FROM workflows WHERE workflow_id = ANY (?) AND status='COMPLETED'
        """;
    try (Connection c = db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setArray(1, c.createArrayOf("text", workflowIds.toArray()));
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return new double[] {rs.getDouble(1), rs.getDouble(2), rs.getDouble(3)};
      }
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
