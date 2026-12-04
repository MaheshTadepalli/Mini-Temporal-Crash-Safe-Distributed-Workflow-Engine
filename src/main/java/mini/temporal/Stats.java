package mini.temporal;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/** Builds the JSON snapshot consumed by both the dashboard and the gRPC stats call. */
public final class Stats {
  private Stats() {}

  public static String collect(Db db) throws Exception {
    try (Connection c = db.get()) {
      ObjectNode root = Jsons.object();
      ObjectNode workflows = root.putObject("workflows");
      workflows.put("total", scalar(c, "SELECT count(*) FROM workflows"));
      workflows.put("running", scalar(c, "SELECT count(*) FROM workflows WHERE status='RUNNING'"));
      workflows.put("completed", scalar(c, "SELECT count(*) FROM workflows WHERE status='COMPLETED'"));
      workflows.put("failed", scalar(c, "SELECT count(*) FROM workflows WHERE status='FAILED'"));
      ObjectNode workers = root.putObject("workers");
      workers.put("online", scalar(c, "SELECT count(*) FROM workers WHERE status='ONLINE' AND lease_expires_at >= now()"));
      workers.put("expired", scalar(c, "SELECT count(*) FROM workers WHERE status='EXPIRED' OR lease_expires_at < now()"));
      ObjectNode activities = root.putObject("activities");
      ObjectNode byStatus = activities.putObject("by_status");
      Map<String, Long> status = grouped(c, "SELECT status, count(*) FROM activities GROUP BY status");
      for (var entry : status.entrySet()) byStatus.put(entry.getKey(), entry.getValue());
      activities.put("retry_wait", status.getOrDefault("RETRY_WAIT", 0L));
      activities.put("dlq", status.getOrDefault("DLQ", 0L));
      activities.put("leased_attempts", scalar(c, """
          SELECT count(*) FROM activity_attempt_events
          WHERE attempt > 1 AND leased_at >= now() - interval '1 minute'
          """));
      root.put("throughput_per_sec", throughput(c));
      root.put("p50_latency_ms", latency(c, 0.50));
      root.put("p95_latency_ms", latency(c, 0.95));
      root.put("p99_latency_ms", latency(c, 0.99));
      root.put("duplicate_count", scalar(c, "SELECT count(*) FROM duplicate_completions"));
      ArrayNode failures = root.putArray("failures");
      try (PreparedStatement ps = c.prepareStatement(
          "SELECT activity_id, attempts, error FROM dlq ORDER BY created_at DESC LIMIT 20");
          ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          failures.addObject()
              .put("activity_id", rs.getString(1))
              .put("attempts", rs.getInt(2))
              .put("error", rs.getString(3));
        }
      }
      c.commit();
      return Jsons.MAPPER.writeValueAsString(root);
    }
  }

  private static long scalar(Connection c, String sql) throws Exception {
    try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
      rs.next();
      return rs.getLong(1);
    }
  }

  private static Map<String, Long> grouped(Connection c, String sql) throws Exception {
    Map<String, Long> out = new LinkedHashMap<>();
    try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
      while (rs.next()) out.put(rs.getString(1), rs.getLong(2));
    }
    return out;
  }

  private static double throughput(Connection c) throws Exception {
    try (PreparedStatement ps = c.prepareStatement("""
        SELECT count(*)::float / 60.0
        FROM activity_side_effects WHERE created_at >= now() - interval '1 minute'
        """);
        ResultSet rs = ps.executeQuery()) {
      rs.next();
      return rs.getDouble(1);
    }
  }

  private static double latency(Connection c, double percentile) throws Exception {
    try (PreparedStatement ps = c.prepareStatement("""
        SELECT COALESCE(percentile_cont(?) WITHIN GROUP (
          ORDER BY EXTRACT(EPOCH FROM (w.updated_at - w.created_at)) * 1000
        ), 0)
        FROM (SELECT created_at, updated_at FROM workflows WHERE status='COMPLETED'
              ORDER BY updated_at DESC LIMIT 1000) w
        """)) {
      ps.setDouble(1, percentile);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getDouble(1);
      }
    }
  }
}
