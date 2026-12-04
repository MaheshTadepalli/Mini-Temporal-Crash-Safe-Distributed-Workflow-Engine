package mini.temporal;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;

/** Owns the PostgreSQL connection pool and retries short-lived connection outages. */
public final class Db implements AutoCloseable {
  private final HikariDataSource ds;
  private final int connectRetries;

  public Db() {
    HikariConfig cfg = new HikariConfig();
    cfg.setJdbcUrl(env("DATABASE_URL", "jdbc:postgresql://localhost:5432/temporal"));
    cfg.setUsername(env("DATABASE_USER", "temporal"));
    cfg.setPassword(env("DATABASE_PASSWORD", "temporal"));
    cfg.setMaximumPoolSize(Integer.parseInt(env("DATABASE_POOL", "16")));
    // A slow connection attempt should not stall an RPC for the pool's usual long default.
    cfg.setConnectionTimeout(Long.parseLong(env("DATABASE_CONNECTION_TIMEOUT_MS", "3000")));
    // Let the engine start while PostgreSQL is down; get() will keep trying as it recovers.
    cfg.setInitializationFailTimeout(-1);
    cfg.setAutoCommit(false);
    this.ds = new HikariDataSource(cfg);
    this.connectRetries = Math.max(1, Integer.parseInt(env("DATABASE_CONNECT_RETRIES", "5")));
  }

  public Connection get() throws SQLException {
    SQLException lastFailure = null;
    for (int attempt = 1; attempt <= connectRetries; attempt++) {
      try {
        return ds.getConnection();
      } catch (SQLException e) {
        lastFailure = e;
        if (attempt == connectRetries) break;
        // Capped exponential delay plus jitter avoids a synchronized reconnect rush.
        long capMs = Math.min(5_000L, 200L << Math.min(attempt - 1, 4));
        long delayMs = ThreadLocalRandom.current().nextLong(capMs / 2 + 1, capMs + 1);
        try {
          Thread.sleep(delayMs);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new SQLException("Interrupted while waiting to reconnect to PostgreSQL", interrupted);
        }
      }
    }
    throw new SQLException("Could not obtain a PostgreSQL connection after " + connectRetries + " attempts", lastFailure);
  }

  /** Apply versioned SQL changes before the scheduler or RPC server starts accepting work. */
  public void migrate() {
    RuntimeException lastFailure = null;
    String adminUser = env("DATABASE_ADMIN_USER", env("DATABASE_USER", "temporal"));
    String adminPassword = env("DATABASE_ADMIN_PASSWORD", env("DATABASE_PASSWORD", "temporal"));
    String appUser = env("DATABASE_USER", "temporal");
    String appPassword = env("DATABASE_PASSWORD", "temporal");
    HikariConfig migrationConfig = new HikariConfig();
    migrationConfig.setJdbcUrl(env("DATABASE_URL", "jdbc:postgresql://localhost:5432/temporal"));
    migrationConfig.setUsername(adminUser);
    migrationConfig.setPassword(adminPassword);
    migrationConfig.setMaximumPoolSize(2);
    migrationConfig.setConnectionTimeout(Long.parseLong(env("DATABASE_CONNECTION_TIMEOUT_MS", "3000")));
    migrationConfig.setInitializationFailTimeout(-1);
    try (HikariDataSource migrationDataSource = new HikariDataSource(migrationConfig)) {
    for (int attempt = 1; attempt <= connectRetries; attempt++) {
      try {
        if (!adminUser.equals(appUser) || !adminPassword.equals(appPassword)) {
          bootstrapApplicationRole(adminUser, adminPassword, appUser, appPassword);
        }
        Flyway.configure()
            .dataSource(migrationDataSource)
            .locations("classpath:db/migration")
            // Existing installations created from schema.sql start at baseline 0 and apply V1 safely.
            .baselineOnMigrate(true)
            .baselineVersion("0")
            .load()
            .migrate();
        grantApplicationRole(adminUser, adminPassword, appUser, appPassword);
        return;
      } catch (RuntimeException e) {
        lastFailure = e;
        if (attempt == connectRetries) break;
        long capMs = Math.min(5_000L, 250L << Math.min(attempt - 1, 4));
        try {
          Thread.sleep(ThreadLocalRandom.current().nextLong(capMs / 2 + 1, capMs + 1));
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Interrupted while waiting to apply database migrations", interrupted);
        }
      }
    }
    throw new IllegalStateException("Could not apply database migrations after " + connectRetries + " attempts", lastFailure);
    }
  }

  private void bootstrapApplicationRole(String adminUser, String adminPassword, String appUser, String appPassword) {
    if (!appUser.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) throw new IllegalStateException("DATABASE_USER must be a simple PostgreSQL role name");
    try (Connection c = adminConnection(adminUser, adminPassword);
        java.sql.PreparedStatement check = c.prepareStatement("SELECT 1 FROM pg_roles WHERE rolname=?")) {
      c.setAutoCommit(false);
      check.setString(1, appUser);
      boolean exists;
      try (java.sql.ResultSet rs = check.executeQuery()) { exists = rs.next(); }
      String qUser = "\"" + appUser + "\"";
      String qPassword = "'" + appPassword.replace("'", "''") + "'";
      try (java.sql.Statement st = c.createStatement()) {
        st.execute((exists ? "ALTER ROLE " : "CREATE ROLE ") + qUser + " LOGIN PASSWORD " + qPassword);
        st.execute("GRANT CONNECT ON DATABASE \"" + databaseName() + "\" TO " + qUser);
      }
      c.commit();
    } catch (SQLException e) {
      throw new IllegalStateException("Could not create or update the least-privilege application database role", e);
    }
  }

  private void grantApplicationRole(String adminUser, String adminPassword, String appUser, String appPassword) {
    if (adminUser.equals(appUser) && adminPassword.equals(appPassword)) return;
    String qUser = "\"" + appUser + "\"";
    try (Connection c = adminConnection(adminUser, adminPassword)) {
      c.setAutoCommit(false);
      try (java.sql.Statement st = c.createStatement()) {
      st.execute("GRANT USAGE ON SCHEMA public TO " + qUser);
      st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + qUser);
      st.execute("GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO " + qUser);
      st.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO " + qUser);
      st.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO " + qUser);
      }
      c.commit();
    } catch (SQLException e) {
      throw new IllegalStateException("Could not grant database access to the application role", e);
    }
  }

  private Connection adminConnection(String user, String password) throws SQLException {
    return java.sql.DriverManager.getConnection(env("DATABASE_URL", "jdbc:postgresql://localhost:5432/temporal"), user, password);
  }

  private String databaseName() {
    String url = env("DATABASE_URL", "jdbc:postgresql://localhost:5432/temporal");
    String path = url.substring(url.lastIndexOf('/') + 1).split("\\?")[0];
    if (!path.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) throw new IllegalStateException("DATABASE_URL must include a simple database name");
    return path;
  }

  public static String env(String name, String fallback) {
    String value = System.getenv(name);
    return value == null || value.isBlank() ? fallback : value;
  }

  @Override
  public void close() {
    // Closing the pool releases its housekeeping thread and any idle connections.
    ds.close();
  }
}
