package mini.temporal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.protobuf.services.HealthStatusManager;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Starts PostgreSQL access, the periodic scheduler, gRPC API, and static dashboard HTTP server. */
public final class EngineApp {
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(EngineApp.class);
  private EngineApp() {}

  public static void main(String[] args) throws Exception {
    boolean production = "production".equalsIgnoreCase(Db.env("APP_ENV", "development"));
    boolean tls = Boolean.parseBoolean(Db.env("GRPC_TLS", "false"));
    boolean trustedTlsTermination = Boolean.parseBoolean(Db.env("TRUSTED_TLS_TERMINATION", "false"));
    boolean dashboardTrustProxy = Boolean.parseBoolean(Db.env("DASHBOARD_TRUST_PROXY", "false"));
    EngineSecurity.Tokens tokens = EngineSecurity.tokens();
    if (production && !tls && !trustedTlsTermination) {
      throw new IllegalStateException("production requires GRPC_TLS or an explicitly trusted private TLS-terminating load balancer");
    }
    if (production && !dashboardTrustProxy) {
      throw new IllegalStateException("production dashboard must be protected by an authenticated trusted reverse proxy");
    }
    if (production && Db.env("DATABASE_PASSWORD", "").length() < 20) {
      throw new IllegalStateException("DATABASE_PASSWORD must be supplied from a secret and be at least 20 characters in production");
    }
    if (production && !Db.env("DATABASE_URL", "").contains("sslmode=verify-full")) {
      throw new IllegalStateException("production DATABASE_URL must enable sslmode=verify-full");
    }
    if (tls && (!new java.io.File(Db.env("GRPC_TLS_CERT", "/run/certs/server.crt")).canRead()
        || !new java.io.File(Db.env("GRPC_TLS_KEY", "/run/certs/server.key")).canRead())) {
      throw new IllegalStateException("gRPC TLS certificate and private key must be readable");
    }
    Db db = new Db();
    if (Boolean.parseBoolean(Db.env("DB_MIGRATE_ON_STARTUP", "true"))) {
      try {
        db.migrate();
      } catch (RuntimeException e) {
        db.close();
        throw e;
      }
    }
    int workerLease = Integer.parseInt(Db.env("WORKER_LEASE_SECONDS", "10"));
    int activityLease = Integer.parseInt(Db.env("ACTIVITY_LEASE_SECONDS", "5"));
    int maxAttempts = Integer.parseInt(Db.env("MAX_ATTEMPTS", "5"));
    if (workerLease < 3 || activityLease < 1 || maxAttempts < 1) {
      db.close();
      throw new IllegalStateException("worker lease must be >=3s, activity lease >=1s, and max attempts >=1");
    }
    Scheduler scheduler = new Scheduler(db, maxAttempts);
    scheduler.start();
    HealthStatusManager health = new HealthStatusManager();
    health.setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.SERVING);
    NettyServerBuilder grpcBuilder = NettyServerBuilder.forPort(Integer.parseInt(Db.env("GRPC_PORT", "50051")))
        .addService(new EngineService(db, workerLease, activityLease))
        .addService(health.getHealthService())
        .intercept(EngineSecurity.authentication(tokens.workerToken(), tokens.operatorToken()));
    if (tls) {
      grpcBuilder.useTransportSecurity(
          new java.io.File(Db.env("GRPC_TLS_CERT", "/run/certs/server.crt")),
          new java.io.File(Db.env("GRPC_TLS_KEY", "/run/certs/server.key")));
    }
    Server grpc;
    try {
      grpc = grpcBuilder.build().start();
    } catch (RuntimeException e) {
      scheduler.close();
      db.close();
      throw e;
    }
    HttpServer http;
    try {
      http = dashboard(db, Integer.parseInt(Db.env("HTTP_PORT", "8080")), tokens.operatorToken(), dashboardTrustProxy);
    } catch (IOException | RuntimeException e) {
      grpc.shutdownNow();
      scheduler.close();
      db.close();
      throw e;
    }
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      http.stop(0);
      health.setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.NOT_SERVING);
      scheduler.close();
      grpc.shutdown();
      try {
        if (!grpc.awaitTermination(10, TimeUnit.SECONDS)) grpc.shutdownNow();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        grpc.shutdownNow();
      }
      db.close();
    }));
    LOG.info("engine_ready grpc_port={} http_port={}", Db.env("GRPC_PORT", "50051"), Db.env("HTTP_PORT", "8080"));
    grpc.awaitTermination();
  }

  private static HttpServer dashboard(Db db, int port, String operatorToken, boolean trustProxy) throws IOException {
    // /api/stats is dynamic JSON; all other paths serve the bundled static dashboard files.
    HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
    server.setExecutor(Executors.newFixedThreadPool(8, task -> {
      Thread thread = new Thread(task, "dashboard-http");
      thread.setDaemon(true);
      return thread;
    }));
    server.createContext("/healthz", ex -> respond(ex, "text/plain", "ok".getBytes(StandardCharsets.UTF_8)));
    server.createContext("/readyz", ex -> {
      if (!"GET".equals(ex.getRequestMethod())) {
        respond(ex, "text/plain", "method not allowed".getBytes(StandardCharsets.UTF_8), 405);
        return;
      }
      try (java.sql.Connection c = db.get(); java.sql.PreparedStatement ps = c.prepareStatement("SELECT 1")) {
        ps.executeQuery().close();
        c.commit();
        respond(ex, "text/plain", "ready".getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
        respond(ex, "text/plain", "database unavailable".getBytes(StandardCharsets.UTF_8), 503);
      }
    });
    server.createContext("/api/stats", ex -> {
      if (!"GET".equals(ex.getRequestMethod())) {
        respond(ex, "application/json", "{\"error\":\"method not allowed\"}".getBytes(StandardCharsets.UTF_8), 405);
        return;
      }
      if (!dashboardAuthorized(ex, operatorToken, trustProxy)) {
        respond(ex, "application/json", "{\"error\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8), 401);
        return;
      }
      try {
        respond(ex, "application/json", Stats.collect(db).getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
        LOG.warn("dashboard_stats_unavailable", e);
        respond(ex, "application/json", "{\"error\":\"stats unavailable\"}".getBytes(StandardCharsets.UTF_8), 500);
      }
    });
    server.createContext("/", ex -> {
      if (!"GET".equals(ex.getRequestMethod())) {
        respond(ex, "text/plain", "method not allowed".getBytes(StandardCharsets.UTF_8), 405);
        return;
      }
      String path = ex.getRequestURI().getPath();
      if (trustProxy && !dashboardAuthorized(ex, operatorToken, true)) {
        respond(ex, "text/plain", "unauthorized".getBytes(StandardCharsets.UTF_8), 401);
        return;
      }
      if (path.equals("/")) path = "/index.html";
      if (!path.equals("/index.html") && !path.equals("/app.js") && !path.equals("/styles.css")) {
        respond(ex, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 404);
        return;
      }
      byte[] bytes = resource("/public" + path);
      String type = path.endsWith(".css") ? "text/css" : path.endsWith(".js") ? "application/javascript" : "text/html";
      respond(ex, type, bytes == null ? "not found".getBytes(StandardCharsets.UTF_8) : bytes, bytes == null ? 404 : 200);
    });
    server.start();
    return server;
  }

  private static boolean dashboardAuthorized(HttpExchange ex, String operatorToken, boolean trustProxy) {
    if (trustProxy) {
      // Only enable this when network policy prevents bypassing the authenticating ALB/proxy.
      String identity = ex.getRequestHeaders().getFirst("x-amzn-oidc-identity");
      return identity != null && !identity.isBlank() && identity.length() <= 512
          && identity.indexOf('\r') < 0 && identity.indexOf('\n') < 0;
    }
    return EngineSecurity.authorized(ex.getRequestHeaders().getFirst("Authorization"), operatorToken);
  }

  private static byte[] resource(String path) throws IOException {
    try (InputStream in = EngineApp.class.getResourceAsStream(path)) {
      return in == null ? null : in.readAllBytes();
    }
  }

  private static void respond(HttpExchange ex, String type, byte[] bytes) throws IOException {
    respond(ex, type, bytes, 200);
  }

  private static void respond(HttpExchange ex, String type, byte[] bytes, int code) throws IOException {
    ex.getResponseHeaders().add("Content-Type", type);
    ex.getResponseHeaders().add("X-Content-Type-Options", "nosniff");
    ex.getResponseHeaders().add("X-Frame-Options", "DENY");
    ex.getResponseHeaders().add("Referrer-Policy", "no-referrer");
    ex.getResponseHeaders().add("Content-Security-Policy",
        "default-src 'self'; script-src 'self'; style-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'");
    ex.getResponseHeaders().add("Cache-Control", "no-store");
    ex.sendResponseHeaders(code, bytes.length);
    try (OutputStream out = ex.getResponseBody()) {
      out.write(bytes);
    }
  }
}
