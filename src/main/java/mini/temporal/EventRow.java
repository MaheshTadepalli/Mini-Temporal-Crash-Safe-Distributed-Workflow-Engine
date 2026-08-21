package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;

public record EventRow(long seq, String type, JsonNode payload) {}
