package mini.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Verifies that retries send the same key an idempotent HTTP provider can deduplicate. */
class ActivityExecutorTest {
  @Test
  void externalRequestRepeatsStableIdempotencyKey() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    AtomicInteger sideEffects = new AtomicInteger();
    Map<String, String> completedByKey = new HashMap<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/activity", exchange -> {
      calls.incrementAndGet();
      String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
      String response = completedByKey.computeIfAbsent(key, ignored -> {
        sideEffects.incrementAndGet();
        return "effect-result";
      });
      byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(200, bytes.length);
      try (var output = exchange.getResponseBody()) { output.write(bytes); }
    });
    server.start();
    try {
      ActivityExecutor executor = new ActivityExecutor(
          "http://127.0.0.1:" + server.getAddress().getPort() + "/activity");
      String first = executor.execute("{}", "workflow:activity:1", 0, 0);
      String retried = executor.execute("{}", "workflow:activity:1", 0, 0);
      assertEquals("effect-result", first);
      assertEquals(first, retried);
      assertEquals(2, calls.get());
      assertEquals(1, sideEffects.get());
    } finally {
      server.stop(0);
    }
  }
}
