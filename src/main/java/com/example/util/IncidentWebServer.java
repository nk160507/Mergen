package com.example.util;

import com.example.diagnostics.IncidentReport;
import com.example.diagnostics.SuspectedComponent;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.logging.Logger;

/**
 * Embedded HTTP server that serves incident triage pages.
 * Starts on the configurable port (default 8080) and registers the
 * {@link IncidentRouteHandler} for the {@code /incident} endpoint.
 */
public class IncidentWebServer {
    private static final Logger LOG = Logger.getLogger(IncidentWebServer.class.getName());
    private HttpServer server;
    private final int port;

    private IncidentWebServer(int port) {
        this.port = port;
    }

    /** Returns the actual port the server is listening on (useful when 0 was specified). */
    public int getPort() {
        if (server != null) {
            return server.getAddress().getPort();
        }
        return -1;
    }

    /** Returns true if the server is running. */
    public boolean isRunning() {
        return server != null;
    }

    /** Starts the server. If already running, this is a no-op. */
        /** Starts the server. If already running, this is a no-op.
     * Any failure to bind to the desired port will be logged and the server will not start,
     * but the application will continue running (GUI will still appear). */
    public synchronized void start() {
        if (server != null) {
            LOG.info(() -> "IncidentWebServer is already running on port " + getPort());
            return;
        }
        try {
            // Try the configured port first; fall back to an OS‑assigned free port on failure.
            try {
                server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
            } catch (IOException e) {
                LOG.warning(() -> "Port " + port + " unavailable, falling back to an ephemeral port: " + e.getMessage());
                server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            }
            server.createContext("/incident", new IncidentRouteHandler());
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                if ("/".equals(path) || path == null || path.isEmpty()) {
                    exchange.getResponseHeaders().add("Location", "/incident?id=demo");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                } else {
                    byte[] notFound = "<html><body><h3>404 Not Found</h3><p>Access the triage dashboard at <a href='/incident?id=demo'>/incident?id=demo</a></p></body></html>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(404, notFound.length);
                    try (java.io.OutputStream os = exchange.getResponseBody()) {
                        os.write(notFound);
                    }
                }
            });
            server.setExecutor(null); // default executor
            server.start();
            LOG.info(() -> "IncidentWebServer started on http://localhost:" + getPort() + "/incident?id=demo");
        } catch (Exception ex) {
            LOG.severe(() -> "Failed to start IncidentWebServer: " + ex.getMessage());
        }
    }

    /** Stops the server gracefully. */
    public void stop() {
        if (server != null) {
            server.stop(0);
            LOG.info(() -> "IncidentWebServer stopped.");
        }
    }

    /** Factory method that reads the port from a system property or defaults to 8080. */
    public static IncidentWebServer create() {
        String portProp = System.getProperty("incident.web.port", "8080");
        int p;
        try {
            p = Integer.parseInt(portProp);
        } catch (NumberFormatException e) {
            LOG.warning(() -> "Invalid port property 'incident.web.port='" + portProp + ", falling back to 8080");
            p = 8080;
        }
        return new IncidentWebServer(p);
    }
}
