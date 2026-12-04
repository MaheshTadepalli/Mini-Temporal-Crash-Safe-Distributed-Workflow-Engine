package mini.temporal;

/** Single jar entry point that routes to engine, worker, or command-line client mode. */
public final class App {
  private App() {}

  public static void main(String[] args) throws Exception {
    String mode = args.length == 0 ? "engine" : args[0];
    if ("worker".equalsIgnoreCase(mode)) {
      WorkerApp.main(args);
      return;
    }
    if ("client".equalsIgnoreCase(mode)) {
      ClientApp.main(args);
      return;
    }
    if ("migrate".equalsIgnoreCase(mode)) {
      try (Db db = new Db()) {
        db.migrate();
      }
      return;
    }
    EngineApp.main(args);
  }
}
