package mini.temporal;

import java.net.HttpURLConnection;
import java.net.URI;

/** Docker readiness check: succeeds only when the engine listener and PostgreSQL are available. */
public final class HealthProbe {
  private HealthProbe() {}

  public static void main(String[] args) throws Exception {
    HttpURLConnection connection = (HttpURLConnection) URI.create(
        "http://127.0.0.1:" + Db.env("HTTP_PORT", "8080") + "/readyz").toURL().openConnection();
    connection.setConnectTimeout(1_500);
    connection.setReadTimeout(1_500);
    if (connection.getResponseCode() != 200) System.exit(1);
    connection.disconnect();
  }
}
