package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Reads and appends the durable, ordered event history for workflows. */
public final class EventStore {
  public List<EventRow> load(Connection c, String workflowId) throws SQLException {
    // Sequence order is essential: replay must observe events in the order they committed.
    try (PreparedStatement ps = c.prepareStatement(
        "SELECT seq,event_type,payload FROM workflow_events WHERE workflow_id=? ORDER BY seq")) {
      ps.setString(1, workflowId);
      try (ResultSet rs = ps.executeQuery()) {
        List<EventRow> rows = new ArrayList<>();
        while (rs.next()) {
          rows.add(new EventRow(
              rs.getLong(1),
              rs.getString(2),
              Jsons.MAPPER.readTree(rs.getString(3))));
        }
        return rows;
      } catch (Exception e) {
        throw new SQLException(e);
      }
    }
  }

  public void append(Connection c, String workflowId, String type, JsonNode payload) throws SQLException {
    // Callers append within their state-change transaction so event and state commit together.
    try (PreparedStatement ps = c.prepareStatement("""
        INSERT INTO workflow_events(workflow_id, seq, event_type, payload)
        VALUES (?, COALESCE((SELECT max(seq)+1 FROM workflow_events WHERE workflow_id=?), 1), ?, ?::jsonb)
        """)) {
      ps.setString(1, workflowId);
      ps.setString(2, workflowId);
      ps.setString(3, type);
      ps.setString(4, payload.toString());
      ps.executeUpdate();
    }
  }
}
