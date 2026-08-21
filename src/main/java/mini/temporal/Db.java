package mini.temporal;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;

public final class Db implements AutoCloseable {
  private final HikariDataSource ds;

  public Db() {
    HikariConfig cfg = new HikariConfig();
    cfg.setJdbcUrl(env("DATABASE_URL", "jdbc:postgresql://localhost:5432/temporal"));
    cfg.setUsername(env("DATABASE_USER", "temporal"));
    cfg.setPassword(env("DATABASE_PASSWORD", "temporal"));
    cfg.setMaximumPoolSize(Integer.parseInt(env("DATABASE_POOL", "16")));
    cfg.setAutoCommit(false);
    this.ds = new HikariDataSource(cfg);
  }

  public Connection get() throws SQLException {
    return ds.getConnection();
  }

  public static String env(String name, String fallback) {
    String value = System.getenv(name);
    return value == null || value.isBlank() ? fallback : value;
  }

  @Override
  public void close() {
    ds.close();
  }
}
