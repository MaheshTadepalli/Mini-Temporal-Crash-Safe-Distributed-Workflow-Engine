package mini.temporal;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Random;

/** Runs the demo activity or optionally calls an external HTTP API using a stable dedupe key. */
final class ActivityExecutor {
  private final String endpoint;
  private final HttpClient http = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(3))
      .build();
  private final Random random = new Random();

  ActivityExecutor() {
    this(Db.env("EXTERNAL_API_URL", ""));
  }

  ActivityExecutor(String endpoint) {
    this.endpoint = endpoint;
  }

  /**
   * If the external request succeeds but the worker crashes before completion is saved,
   * the engine may deliver it again. The external service must store and honor this same key.
   */
  String execute(String input, String idempotencyKey, int activityMs, int failPercent)
      throws IOException, InterruptedException {
    if (!endpoint.isBlank()) {
      HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
          .timeout(Duration.ofSeconds(10))
          .header("Content-Type", "application/json")
          .header("Idempotency-Key", idempotencyKey)
          .POST(HttpRequest.BodyPublishers.ofString(input))
          .build();
      HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() < 200 || response.statusCode() >= 300) {
        throw new IOException("External API returned HTTP " + response.statusCode());
      }
      return response.body();
    }

    // Without an endpoint, simulate work for local demos and failure tests.
    Thread.sleep(activityMs);
    if (random.nextInt(100) < failPercent) {
      throw new IOException("simulated worker failure");
    }
    return "ok";
  }
}
