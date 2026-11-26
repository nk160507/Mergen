package com.example.util;

import com.example.database.Developer;
import com.example.diagnostics.IncidentReport;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service responsible for sending incident alert emails to developers.
 *
 * <p>The service loads SMTP configuration from {@code email.properties} located on the classpath.
 * It builds a simple HTML email containing the incident title, summary, severity badge, description,
 * and a clickable link to the triage UI.
 */
public class EmailNotificationService {
    private static final Logger LOGGER = Logger.getLogger(EmailNotificationService.class.getName());
    private static final String PROPERTIES_FILE = "email.properties";

    private final Session session;
    private final String fromAddress;

    public EmailNotificationService() {
        Properties props = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(PROPERTIES_FILE)) {
            if (in == null) {
                throw new IllegalStateException("Unable to locate " + PROPERTIES_FILE + " on classpath.");
            }
            props.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load email configuration", e);
        }

        // Extract optional from address; fall back to username if not set.
        this.fromAddress = props.getProperty("mail.smtp.from", props.getProperty("mail.smtp.username"));

        // Create a mail session with authentication if required.
        boolean auth = Boolean.parseBoolean(props.getProperty("mail.smtp.auth", "false"));
        if (auth) {
            final String username = props.getProperty("mail.smtp.username");
            final String password = props.getProperty("mail.smtp.password");
            this.session = Session.getInstance(props, new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(username, password);
                }
            });
        } else {
            this.session = Session.getInstance(props);
        }
    }

    /**
     * Builds the triage URL pointing to the incident on the running web server.
     *
     * @param port       the port the web server is listening on
     * @param incidentId the ID of the incident
     * @return the formatted triage URL
     */
    public static String buildTriageUrl(int port, String incidentId) {
        return "http://localhost:" + port + "/incident?id=" + incidentId;
    }

    /**
     * Overloaded helper that uses the incident's ID and the web server's port.
     *
     * @param server   the running incident web server
     * @param incident the incident report
     * @return the formatted triage URL
     */
    public static String buildTriageUrl(IncidentWebServer server, IncidentReport incident) {
        return buildTriageUrl(server.getPort(), incident.getId());
    }

    /**
     * Sends an incident alert email to each developer in the provided list,
     * automatically building the triage URL from the running web server.
     *
     * @param recipients list of developers to notify
     * @param incident   the incident report to include in the email body
     * @param server     the running incident web server
     */
    public void sendIncidentAlert(List<Developer> recipients, IncidentReport incident, IncidentWebServer server) {
        sendIncidentAlert(recipients, incident, buildTriageUrl(server, incident));
    }

    /**
     * Sends an incident alert email to each developer in the provided list.
     *
     * @param recipients list of developers to notify
     * @param incident   the incident report to include in the email body
     * @param triageUrl  URL to the local triage web UI for this incident
     */
    public void sendIncidentAlert(List<Developer> recipients, IncidentReport incident, String triageUrl) {
        if (recipients == null || recipients.isEmpty()) {
            LOGGER.warning("No recipients provided for incident alert; skipping email dispatch.");
            return;
        }
        for (Developer developer : recipients) {
            try {
                Message message = new MimeMessage(session);
                message.setFrom(new InternetAddress(fromAddress));
                message.setRecipient(Message.RecipientType.TO, new InternetAddress(developer.getEmail()));
                message.setSubject("[Incident] " + incident.getTitle());
                message.setContent(buildHtmlBody(incident, triageUrl), "text/html; charset=UTF-8");
                Transport.send(message);
                LOGGER.info(() -> "Incident alert sent to " + developer.getEmail());
            } catch (MessagingException e) {
                LOGGER.log(Level.WARNING, "Failed to send incident email to " + developer.getEmail(), e);
            }
        }
    }

    private String buildHtmlBody(IncidentReport incident, String triageUrl) {
        String badgeColor = severityColor(incident.getSeverityLevel());
        StringBuilder sb = new StringBuilder();
        sb.append("<html><body>");
        sb.append("<h2 style=\"color:#333\">Incident Alert: ")
          .append(escapeHtml(incident.getTitle()))
          .append("</h2>");
        sb.append("<p>")
          .append(escapeHtml(incident.getSummary()))
          .append("</p>");
        sb.append("<p>Severity: <span style='background-color:")
          .append(badgeColor)
          .append(";color:#fff;padding:2px 6px;border-radius:4px;'>")
          .append(incident.getSeverityLevel())
          .append("</span></p>");
        if (incident.getDescription() != null && !incident.getDescription().isBlank()) {
            sb.append("<h4>Description</h4><p>")
              .append(escapeHtml(incident.getDescription()))
              .append("</p>");
        }
        sb.append("<p>View details: <a href='")
          .append(escapeHtml(triageUrl))
          .append("'>Triage Dashboard</a></p>");
        sb.append("</body></html>");
        return sb.toString();
    }

    private String severityColor(int level) {
        // Simple mapping: 1‑green, 2‑lightgreen, 3‑orange, 4‑orangered, 5‑red
        return switch (level) {
            case 1 -> "#28a745"; // green
            case 2 -> "#85c44c"; // light green
            case 3 -> "#fd7e14"; // orange
            case 4 -> "#e8592c"; // orangered
            case 5 -> "#dc3545"; // red
            default -> "#6c757d"; // gray for unknown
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
