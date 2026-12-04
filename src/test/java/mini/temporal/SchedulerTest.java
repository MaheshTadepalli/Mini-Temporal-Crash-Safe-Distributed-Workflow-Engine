package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Unit tests for scheduler retry delay behavior; these tests need no running database. */
class SchedulerTest {
  @Test
  void backoffGrowsWithAttemptsAndHasBoundedJitter() {
    long first = Scheduler.backoffMillis(1);
    long third = Scheduler.backoffMillis(3);

    assertTrue(first >= 250);
    assertTrue(first < 400);
    assertTrue(third >= 1000);
    assertTrue(third < 1500);
  }
}
