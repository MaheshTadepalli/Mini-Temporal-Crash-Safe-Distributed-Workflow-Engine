package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Verifies that the event history reconstructs the expected workflow state. */
class WorkflowStateTest {
  @Test
  void replayRecoversCompletedAndNextScheduledState() {
    List<EventRow> history = List.of(
        new EventRow(1, "WorkflowStarted", Jsons.object().put("activity_count", 3)),
        new EventRow(2, "ActivityScheduled", Jsons.object().put("activity_index", 1)),
        new EventRow(3, "ActivityCompleted", Jsons.object().put("activity_index", 1).put("result", "first-result")),
        new EventRow(4, "ActivityScheduled", Jsons.object().put("activity_index", 2)));

    WorkflowState state = WorkflowState.replay(history, Jsons.MAPPER);

    assertEquals(3, state.targetActivities);
    assertTrue(state.scheduled.contains(1));
    assertTrue(state.completed.contains(1));
    assertEquals("first-result", state.results.get(1));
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

  @Test
  void replayRecognizesWorkflowFailureAsTerminal() {
    List<EventRow> history = List.of(
        new EventRow(1, "WorkflowStarted", Jsons.object().put("activity_count", 1)),
        new EventRow(2, "WorkflowFailed", Jsons.object().put("activity_index", 1)));

    WorkflowState state = WorkflowState.replay(history, Jsons.MAPPER);

    assertTrue(state.workflowFailed);
    assertEquals(-1, state.nextToSchedule());
  }
}
