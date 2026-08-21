package mini.temporal;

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
    EngineApp.main(args);
  }
}
