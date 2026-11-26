package com.example.util;

import java.io.File;
import java.io.IOException;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Utility that ensures required background services (MySQL) are running
 * before the main application starts.
 *
 * <p>Supports Windows, macOS, and Linux by detecting the OS at runtime and
 * locating the correct service binaries and background daemon commands.
 */
public final class ServiceStarter {
    private static final Logger LOG = Logger.getLogger(ServiceStarter.class.getName());
    private static final int MYSQL_PORT = 3306;

    private ServiceStarter() { }

    /** Result describing which services are up and any errors. */
    public static final class Result {
        public final boolean mysqlRunning;
        public final List<String> errors = new ArrayList<>();

        public Result(boolean mysql) {
            this.mysqlRunning = mysql;
        }

        public boolean allOk() {
            return mysqlRunning && errors.isEmpty();
        }

        @Override
        public String toString() {
            return String.format("ServiceStarter.Result{mysql=%s, errors=%s}", mysqlRunning, errors);
        }
    }

    /** Public entry point used by the application to verify and ensure background services. */
    public static Result ensureServices() {
        boolean mysqlOk = ensureMySQL();
        Result r = new Result(mysqlOk);
        if (!mysqlOk) {
            r.errors.add("MySQL service not started on port " + MYSQL_PORT + " (verify MySQL service or credentials).");
        }
        LOG.info(() -> "Service startup result: " + r);
        return r;
    }

    // ---------------------------------------------------------------------
    // MySQL handling
    // ---------------------------------------------------------------------
    private static boolean ensureMySQL() {
        if (isPortOpen(MYSQL_PORT)) {
            LOG.info("MySQL already listening on port " + MYSQL_PORT);
            return true;
        }

        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        LOG.info("MySQL port " + MYSQL_PORT + " not listening. Attempting to start MySQL service...");

        if (os.contains("win")) {
            // Try Windows services: MySQL80, MySQL, MySQL57
            String[] winServices = {"MySQL80", "MySQL", "MySQL57"};
            for (String svc : winServices) {
                if (startWindowsService(svc)) {
                    if (waitForPort(MYSQL_PORT, Duration.ofSeconds(8))) {
                        LOG.info("MySQL started successfully via Windows service: " + svc);
                        return true;
                    }
                }
            }
        } else if (os.contains("mac")) {
            runCommand(List.of("brew", "services", "start", "mysql"), "MySQL (Homebrew)");
            if (waitForPort(MYSQL_PORT, Duration.ofSeconds(8))) {
                return true;
            }
        } else {
            runCommand(List.of("systemctl", "start", "mysql"), "MySQL (systemctl)");
            if (waitForPort(MYSQL_PORT, Duration.ofSeconds(8))) {
                return true;
            }
        }

        if (isPortOpen(MYSQL_PORT)) {
            return true;
        }

        LOG.warning("Could not automatically start MySQL. If it requires administrator privileges, please start 'MySQL80' manually.");
        return false;
    }

    private static boolean startWindowsService(String serviceName) {
        try {
            ProcessBuilder pb = new ProcessBuilder("cmd.exe", "/c", "net", "start", serviceName);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process p = pb.start();
            int rc = p.waitFor();
            return rc == 0 || rc == 2; // 0 = started, 2 = already running
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // Helper utilities
    // ---------------------------------------------------------------------
    public static boolean isPortOpen(int port) {
        try (Socket s = new Socket("127.0.0.1", port)) {
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static boolean waitForPort(int port, Duration timeout) {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            if (isPortOpen(port)) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static boolean runCommand(List<String> command, String serviceName) {
        LOG.info(() -> "Starting " + serviceName + " with: " + String.join(" ", command));
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        try {
            Process proc = pb.start();
            int rc = proc.waitFor();
            return rc == 0;
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Exception while starting " + serviceName, e);
            return false;
        }
    }
}
