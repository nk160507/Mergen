package com.example.database;

import com.example.config.ConfigLoader;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Provides a resilient pooled DataSource using HikariCP with lazy re-initialization,
 * automated database creation, and automatic schema migration.
 */
public class DatabaseConfig {
    private static final Logger LOGGER = Logger.getLogger(DatabaseConfig.class.getName());

    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/incident_db?useSSL=false&allowPublicKeyRetrieval=true&createDatabaseIfNotExist=true&serverTimezone=UTC";

    // Keep URL constant accessible for reflection-based unit tests
    private static final String URL = ConfigLoader.getProperty("db.url", DEFAULT_URL);

    private static volatile HikariDataSource DATA_SOURCE;
    private static volatile boolean schemaInitialized = false;

    static {
        // Attempt initial configuration; non-fatal if MySQL is offline during class loading
        initDataSource();
    }

    /**
     * Initializes or re-initializes the HikariCP DataSource.
     */
    public static synchronized void initDataSource() {
        if (DATA_SOURCE != null && !DATA_SOURCE.isClosed()) {
            return;
        }

        try {
            String jdbcUrl = URL;
            if (!jdbcUrl.contains("createDatabaseIfNotExist")) {
                jdbcUrl += (jdbcUrl.contains("?") ? "&" : "?") + "createDatabaseIfNotExist=true";
            }
            if (!jdbcUrl.contains("serverTimezone")) {
                jdbcUrl += (jdbcUrl.contains("?") ? "&" : "?") + "serverTimezone=UTC";
            }

            String user = ConfigLoader.getProperty("db.user", "root");
            String password = ConfigLoader.getProperty("db.password", "");
            if ("YOUR_DB_PASSWORD".equals(password)) {
                String envPass = System.getenv("DB_PASSWORD");
                password = (envPass != null) ? envPass : "";
            }

            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(jdbcUrl);
            config.setUsername(user);
            config.setPassword(password);

            // Pool sizing and timeouts
            config.setMaximumPoolSize(10);
            config.setMinimumIdle(1);
            config.setConnectionTimeout(2_500);
            config.setValidationTimeout(1_500);
            config.setIdleTimeout(600_000);
            config.setMaxLifetime(1_800_000);

            // Crucial: -1 prevents Hikari from failing fast and permanently destroying the pool if MySQL is briefly busy
            config.setInitializationFailTimeout(-1);

            DATA_SOURCE = new HikariDataSource(config);
            LOGGER.info("HikariCP DataSource configured successfully for " + jdbcUrl);
        } catch (Throwable e) {
            LOGGER.log(Level.WARNING, "Failed to initialize HikariCP DataSource: " + e.getMessage());
        }
    }

    /**
     * Retrieves a connection from the HikariCP pool.
     * Automatically attempts re-initialization if the pool was closed or previously offline.
     */
    public static Connection getConnection() throws SQLException {
        if (DATA_SOURCE == null || DATA_SOURCE.isClosed()) {
            initDataSource();
        }

        if (DATA_SOURCE == null) {
            throw new SQLException("HikariCP DataSource is not available. Please verify MySQL service and credentials.");
        }

        Connection conn = DATA_SOURCE.getConnection();

        // Ensure schema tables exist on first successful connection
        if (!schemaInitialized) {
            synchronized (DatabaseConfig.class) {
                if (!schemaInitialized) {
                    initSchema(conn);
                    schemaInitialized = true;
                }
            }
        }

        return conn;
    }

    /**
     * Executes schema.sql on the database to ensure all required tables exist.
     */
    private static void initSchema(Connection conn) {
        try (InputStream in = DatabaseConfig.class.getClassLoader().getResourceAsStream("schema.sql")) {
            if (in == null) return;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("--") || trimmed.startsWith("#")) continue;
                    sb.append(line).append("\n");
                }
            }
            String[] stmts = sb.toString().split(";");
            try (Statement st = conn.createStatement()) {
                for (String sql : stmts) {
                    String trimmed = sql.trim();
                    if (!trimmed.isEmpty()) {
                        st.execute(trimmed);
                    }
                }
            }
            LOGGER.info("Database schema verified/created successfully.");
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Note on schema initialization: " + e.getMessage());
        }
    }

    /**
     * Exposes the DataSource for DAO implementations that prefer to use it directly.
     */
    public static DataSource getDataSource() {
        if (DATA_SOURCE == null || DATA_SOURCE.isClosed()) {
            initDataSource();
        }
        return DATA_SOURCE;
    }
}
