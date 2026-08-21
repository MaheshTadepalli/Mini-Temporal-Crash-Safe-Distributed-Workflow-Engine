package mini.temporal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

public final class EngineApp {
  private EngineApp() {}

  public static void main(String[] args) throws Exception {
    Db db = new Db();
    int workerLease = Integer.parseInt(Db.env("WORKER_LEASE_SECONDS", "10"));
    int activityLease = Integer.parseInt(Db.env("ACTIVITY_LEASE_SECONDS", "5"));
    int maxAttempts = Integer.parseInt(Db.env("MAX_ATTEMPTS", "5"));
    Scheduler scheduler = new Scheduler(db, maxAttempts);
    scheduler.start();
    Server grpc = NettyServerBuilder.forPort(Integer.parseInt(Db.env("GRPC_PORT", "50051")))
        .addService(new EngineService(db, workerLease, activityLease))
        .build()
        .start();
    HttpServer http = dashboard(db, Integer.parseInt(Db.env("HTTP_PORT", "8080")));
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      http.stop(0);
      grpc.shutdownNow();
      scheduler.close();
      db.close();
    }));
    System.out.println("engine ready grpc=50051 http=8080");
    grpc.awaitTermination();
  }

  private static HttpServer dashboard(Db db, int port) throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
    server.createContext("/api/stats", ex -> {
      try {
        respond(ex, "application/json", Stats.collect(db).getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
        respond(ex, "application/json", ("{\"error\":\"" + e.getMessage() + "\"}").getBytes(StandardCharsets.UTF_8), 500);
      }
    });
    server.createContext("/", ex -> {
      String path = ex.getRequestURI().getPath();
      if (path.equals("/")) path = "/index.html";
      byte[] bytes = resource("/public" + path);
      String type = path.endsWith(".css") ? "text/css" : path.endsWith(".js") ? "application/javascript" : "text/html";
      respond(ex, type, bytes == null ? "not found".getBytes(StandardCharsets.UTF_8) : bytes, bytes == null ? 404 : 200);
    });
    server.start();
    return server;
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
    ex.sendResponseHeaders(code, bytes.length);
    try (OutputStream out = ex.getResponseBody()) {
      out.write(bytes);
    }
  }
}
