package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;

/** One immutable event read from workflow_events, in workflow sequence order. */
public record EventRow(long seq, String type, JsonNode payload) {}
