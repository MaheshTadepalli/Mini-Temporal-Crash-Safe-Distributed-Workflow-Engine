package mini.temporal;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Stats {
  private Stats() {}

  public static String collect(Db db) throws Exception {
    try (Connection c = db.get()) {
      ObjectNode root = Jsons.object();
      ObjectNode workflows = root.putObject("workflows");
      workflows.put("total", scalar(c, "SELECT count(*) FROM workflows"));
      workflows.put("running", scalar(c, "SELECT count(*) FROM workflows WHERE status='RUNNING'"));
      workflows.put("completed", scalar(c, "SELECT count(*) FROM workflows WHERE status='COMPLETED'"));
      ObjectNode workers = root.putObject("workers");
      workers.put("online", scalar(c, "SELECT count(*) FROM workers WHERE status='ONLINE' AND lease_expires_at >= now()"));
      workers.put("expired", scalar(c, "SELECT count(*) FROM workers WHERE status='EXPIRED' OR lease_expires_at < now()"));
      ObjectNode activities = root.putObject("activities");
      ObjectNode byStatus = activities.putObject("by_status");
      Map<String, Long> status = grouped(c, "SELECT status, count(*) FROM activities GROUP BY status");
      for (var entry : status.entrySet()) byStatus.put(entry.getKey(), entry.getValue());
      activities.put("retry_wait", status.getOrDefault("RETRY_WAIT", 0L));
      activities.put("dlq", status.getOrDefault("DLQ", 0L));
      activities.put("leased_attempts", scalar(c, "SELECT COALESCE(sum(GREATEST(attempt - 1, 0)), 0) FROM activities"));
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
        SELECT count(*)::float / GREATEST(EXTRACT(EPOCH FROM (max(created_at)-min(created_at))), 1)
        FROM activity_side_effects
        """);
        ResultSet rs = ps.executeQuery()) {
      rs.next();
      return rs.getDouble(1);
    }
  }

  private static double latency(Connection c, double percentile) throws Exception {
    try (PreparedStatement ps = c.prepareStatement("""
        SELECT COALESCE(percentile_cont(0.5) WITHIN GROUP (
          ORDER BY EXTRACT(EPOCH FROM (w.updated_at - w.created_at)) * 1000
        ), 0)
        FROM workflows w WHERE status='COMPLETED'
        """.replace("0.5", Double.toString(percentile)));
        ResultSet rs = ps.executeQuery()) {
      rs.next();
      return rs.getDouble(1);
    }
  }
}
