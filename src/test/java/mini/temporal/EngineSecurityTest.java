package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EngineSecurityTest {
  @Test
  void bearerTokenMustMatchExactly() {
    assertTrue(EngineSecurity.authorized("Bearer test-secret", "test-secret"));
    assertFalse(EngineSecurity.authorized(null, "test-secret"));
    assertFalse(EngineSecurity.authorized("Bearer wrong", "test-secret"));
  }

  @Test
  void workerAndOperatorMethodsRequireSeparateRoles() {
    assertEquals("worker", EngineSecurity.tokenForMethod("minitemporal.Engine/RegisterWorker"));
    assertEquals("worker", EngineSecurity.tokenForMethod("minitemporal.Engine/CompleteActivity"));
    assertEquals("operator", EngineSecurity.tokenForMethod("minitemporal.Engine/StartWorkflow"));
    assertEquals("operator", EngineSecurity.tokenForMethod("minitemporal.Engine/GetStats"));
    assertNull(EngineSecurity.tokenForMethod("minitemporal.Engine/Unknown"));
  }
}
