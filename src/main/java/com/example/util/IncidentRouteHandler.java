package com.example.util;

import com.example.diagnostics.IncidentReport;
import com.example.diagnostics.SuspectedComponent;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Handles GET requests for {@code /incident?id=...}. Returns an HTML page that displays the
 * incident details and a ranked checklist of suspected components.
 */
public class IncidentRouteHandler implements HttpHandler {
    private static final Logger LOG = Logger.getLogger(IncidentRouteHandler.class.getName());
    // Simple in‑memory store for demo purposes.
    private static final Map<String, IncidentReport> INCIDENTS = new ConcurrentHashMap<>();

    static {
        // Populate with a dummy incident for quick testing.
        List<SuspectedComponent> comps = new ArrayList<>();
        comps.add(new SuspectedComponent("Database", 0.82, "High error rate observed"));
        comps.add(new SuspectedComponent("Cache", 0.57, "Cache miss spikes"));
        IncidentReport demo = new IncidentReport(
                "demo",
                "Demo Incident",
                "A sample incident for testing the web UI.",
                3,
                "Detailed description of the demo incident.",
                comps);
        INCIDENTS.put(demo.getId(), demo);
    }

    /**
     * Registers an incident in the in-memory store so it can be viewed at /incident?id=...
     *
     * @param report the incident report to register
     */
    public static void registerIncident(IncidentReport report) {
        if (report != null && report.getId() != null) {
            INCIDENTS.put(report.getId(), report);
        }
    }

    /**
     * Retrieves an incident by ID from the store.
     *
     * @param id incident identifier
     * @return the report if present, or null
     */
    public static IncidentReport getIncident(String id) {
        return id != null ? INCIDENTS.get(id) : null;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }
        String query = exchange.getRequestURI().getQuery();
        String id = getIdFromQuery(query);
        if (id == null) {
            sendResponse(exchange, 400, "Missing 'id' query parameter");
            return;
        }
        IncidentReport incident = INCIDENTS.get(id);
        if (incident == null) {
            sendResponse(exchange, 404, "Incident not found");
            return;
        }
        String html = renderIncidentPage(incident);
        exchange.getResponseHeaders().add("Content-Type", "text/html; charset=UTF-8");
        sendResponse(exchange, 200, html);
    }

    private String getIdFromQuery(String query) {
        if (query == null) return null;
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && "id".equals(kv[0])) {
                return URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private void sendResponse(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String renderIncidentPage(IncidentReport incident) {
        StringBuilder sb = new StringBuilder();
        sb.append("<html><head><style>")
          .append("body{font-family:Arial,sans-serif; margin:20px;}")
          .append(".badge{color:#fff;padding:2px 6px;border-radius:4px;}")
          .append(".component{margin:10px 0;}")
          .append("</style></head><body>");
        sb.append("<h2>Incident: ").append(escapeHtml(incident.getTitle())).append("</h2>");
        sb.append("<p>").append(escapeHtml(incident.getSummary())).append("</p>");
        sb.append("<p>Severity: <span class='badge' style='background-color:")
          .append(severityColor(incident.getSeverityLevel()))
          .append("'>").append(incident.getSeverityLevel()).append("</span></p>");
        if (incident.getDescription() != null && !incident.getDescription().isBlank()) {
            sb.append("<h4>Description</h4><p>")
              .append(escapeHtml(incident.getDescription()))
              .append("</p>");
        }
        sb.append("<h3>Suspected Components</h3>");
        List<SuspectedComponent> comps = incident.getComponents() != null ? incident.getComponents() : Collections.emptyList();
        int idx = 1;
        for (SuspectedComponent comp : comps) {
            sb.append("<div class='component'>")
              .append("<input type='checkbox' id='c").append(idx).append("'>")
              .append("<label for='c").append(idx).append("'> <strong>")
              .append(escapeHtml(comp.getName()))
              .append("</strong> (" ).append(String.format("%.0f%%", comp.getProbability()*100)).append(")</label>")
              .append("<p>").append(escapeHtml(comp.getReasoning())).append("</p>")
              .append("</div>");
            idx++;
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private String severityColor(int level) {
        return switch (level) {
            case 1 -> "#28a745"; // green
            case 2 -> "#85c44c"; // light green
            case 3 -> "#fd7e14"; // orange
            case 4 -> "#e8592c"; // orangered
            case 5 -> "#dc3545"; // red
            default -> "#6c757d"; // gray
        };
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }
}
