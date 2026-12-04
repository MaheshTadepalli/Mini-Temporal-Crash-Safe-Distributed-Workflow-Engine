package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** In-memory workflow snapshot rebuilt only from the ordered event history. */
public final class WorkflowState {
  public final int targetActivities;
  public final Set<Integer> scheduled = new HashSet<>();
  public final Set<Integer> completed = new HashSet<>();
  public final Map<Integer, String> results = new HashMap<>();
  public boolean workflowCompleted;
  public boolean workflowFailed;

  private WorkflowState(int targetActivities) {
    this.targetActivities = targetActivities;
  }

  /** Applies events in sequence so the same history always produces the same state. */
  public static WorkflowState replay(List<EventRow> events, ObjectMapper mapper) {
    int count = 0;
    for (EventRow row : events) {
      if ("WorkflowStarted".equals(row.type())) {
        count = row.payload().path("activity_count").asInt();
        break;
      }
    }
    WorkflowState state = new WorkflowState(count);
    for (EventRow row : events) {
      JsonNode p = row.payload();
      switch (row.type()) {
        case "ActivityScheduled" -> state.scheduled.add(p.path("activity_index").asInt());
        case "ActivityCompleted" -> {
          int index = p.path("activity_index").asInt();
          state.completed.add(index);
          if (p.has("result")) state.results.put(index, p.path("result").asText());
        }
        case "WorkflowCompleted" -> state.workflowCompleted = true;
        case "WorkflowFailed" -> state.workflowFailed = true;
        default -> {
        }
      }
    }
    return state;
  }

  public int nextToSchedule() {
    // A failed or completed history is terminal and must never emit more work.
    if (workflowCompleted || workflowFailed) return -1;
    for (int i = 1; i <= targetActivities; i++) {
      if (!scheduled.contains(i)) return i;
      if (!completed.contains(i)) return -1;
    }
    return -1;
  }

  public boolean allDone() {
    return targetActivities > 0 && completed.size() == targetActivities;
  }
}
