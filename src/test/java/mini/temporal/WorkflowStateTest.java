package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class WorkflowStateTest {
  @Test
  void replayRecoversCompletedAndNextScheduledState() {
    List<EventRow> history = List.of(
        new EventRow(1, "WorkflowStarted", Jsons.object().put("activity_count", 3)),
        new EventRow(2, "ActivityScheduled", Jsons.object().put("activity_index", 1)),
        new EventRow(3, "ActivityCompleted", Jsons.object().put("activity_index", 1)),
        new EventRow(4, "ActivityScheduled", Jsons.object().put("activity_index", 2)));

    WorkflowState state = WorkflowState.replay(history, Jsons.MAPPER);

    assertEquals(3, state.targetActivities);
    assertTrue(state.scheduled.contains(1));
    assertTrue(state.completed.contains(1));
    assertEquals(-1, state.nextToSchedule());
    assertFalse(state.allDone());
  }

  @Test
  void replayFindsNextActivityAfterPriorOneCompletes() {
    List<EventRow> history = List.of(
        new EventRow(1, "WorkflowStarted", Jsons.object().put("activity_count", 2)),
        new EventRow(2, "ActivityScheduled", Jsons.object().put("activity_index", 1)),
        new EventRow(3, "ActivityCompleted", Jsons.object().put("activity_index", 1)));

    WorkflowState state = WorkflowState.replay(history, Jsons.MAPPER);

    assertEquals(2, state.nextToSchedule());
  }

  @Test
  void replayMarksWorkflowDoneOnlyAfterAllActivitiesComplete() {
    List<EventRow> history = List.of(
        new EventRow(1, "WorkflowStarted", Jsons.object().put("activity_count", 1)),
        new EventRow(2, "ActivityScheduled", Jsons.object().put("activity_index", 1)),
        new EventRow(3, "ActivityCompleted", Jsons.object().put("activity_index", 1)));

    assertTrue(WorkflowState.replay(history, Jsons.MAPPER).allDone());
  }
}
