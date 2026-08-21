package mini.temporal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WorkflowState {
  public final int targetActivities;
  public final Set<Integer> scheduled = new HashSet<>();
  public final Set<Integer> completed = new HashSet<>();
  public boolean workflowCompleted;

  private WorkflowState(int targetActivities) {
    this.targetActivities = targetActivities;
  }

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
        case "ActivityCompleted" -> state.completed.add(p.path("activity_index").asInt());
        case "WorkflowCompleted" -> state.workflowCompleted = true;
        default -> {
        }
      }
    }
    return state;
  }

  public int nextToSchedule() {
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
