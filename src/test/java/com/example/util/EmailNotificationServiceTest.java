package com.example.util;

import com.example.database.Developer;
import com.example.diagnostics.IncidentReport;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

public class EmailNotificationServiceTest {

    @Test
    @DisplayName("Successfully dispatches incident alert email with HTML content and badge")
    public void testSendIncidentAlertSuccess() throws Exception {
        try (MockedStatic<Transport> mockedTransport = Mockito.mockStatic(Transport.class)) {
            EmailNotificationService service = new EmailNotificationService();

            Developer dev = new Developer(1, "Alice Smith", "alice@example.com", 4, true);
            IncidentReport incident = new IncidentReport(
                    "NullPointerException in AuthFilter",
                    "Critical failure during token verification",
                    5,
                    "Stack trace highlights line 42 in AuthFilter.java"
            );
            String triageUrl = "http://localhost:8080/triage/incident-101";

            service.sendIncidentAlert(List.of(dev), incident, triageUrl);

            ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
            mockedTransport.verify(() -> Transport.send(messageCaptor.capture()), Mockito.times(1));

            Message sentMessage = messageCaptor.getValue();
            assertNotNull(sentMessage);

            // Verify Recipient
            Address[] recipients = sentMessage.getRecipients(Message.RecipientType.TO);
            assertNotNull(recipients);
            assertEquals(1, recipients.length);
            assertEquals(new InternetAddress("alice@example.com"), recipients[0]);

            // Verify Subject
            assertEquals("[Incident] NullPointerException in AuthFilter", sentMessage.getSubject());

            // Verify HTML Body
            Object content = sentMessage.getContent();
            assertNotNull(content);
            String html = content.toString();

            assertTrue(html.contains("Incident Alert: NullPointerException in AuthFilter"), "Email should contain title");
            assertTrue(html.contains("Critical failure during token verification"), "Email should contain summary");
            assertTrue(html.contains("#dc3545"), "Severity 5 should use red badge color");
            assertTrue(html.contains("Stack trace highlights line 42"), "Email should contain description");
            assertTrue(html.contains("http://localhost:8080/triage/incident-101"), "Email should contain clickable triage link");
        }
    }

    @Test
    @DisplayName("Handles multiple recipients and gracefully skips failures without terminating loop")
    public void testSendIncidentAlertMultipleRecipientsWithFailure() throws Exception {
        try (MockedStatic<Transport> mockedTransport = Mockito.mockStatic(Transport.class)) {
            // First call throws MessagingException, second call succeeds
            mockedTransport.when(() -> Transport.send(Mockito.any(Message.class)))
                    .thenThrow(new MessagingException("SMTP connection dropped"))
                    .thenAnswer(invocation -> null);

            EmailNotificationService service = new EmailNotificationService();

            Developer dev1 = new Developer(1, "Failing Dev", "fail@example.com", 3, true);
            Developer dev2 = new Developer(2, "Success Dev", "success@example.com", 3, true);
            IncidentReport incident = new IncidentReport("DB Timeout", "High latency", 3, null);

            assertDoesNotThrow(() -> service.sendIncidentAlert(List.of(dev1, dev2), incident, "http://localhost:8080/triage/1"));

            // Verify Transport.send was invoked for both developers
            mockedTransport.verify(() -> Transport.send(Mockito.any(Message.class)), Mockito.times(2));
        }
    }

    @Test
    @DisplayName("Handles empty or null recipient list safely and logs warning")
    public void testSendIncidentAlert_NoRecipients() {
        try (MockedStatic<Transport> mockedTransport = Mockito.mockStatic(Transport.class)) {
            EmailNotificationService service = new EmailNotificationService();
            IncidentReport incident = new IncidentReport("Warning", "Low disk space", 1, "");

            Logger logger = Logger.getLogger(EmailNotificationService.class.getName());
            List<String> logMessages = new ArrayList<>();
            Handler handler = new Handler() {
                @Override
                public void publish(LogRecord record) {
                    if (record != null && record.getMessage() != null) {
                        logMessages.add(record.getMessage());
                    }
                }
                @Override public void flush() {}
                @Override public void close() throws SecurityException {}
            };
            logger.addHandler(handler);
            try {
                assertDoesNotThrow(() -> service.sendIncidentAlert(null, incident, "http://localhost:8080"));
                assertDoesNotThrow(() -> service.sendIncidentAlert(Collections.emptyList(), incident, "http://localhost:8080"));
                assertTrue(logMessages.stream().anyMatch(msg -> msg.contains("No recipients provided for incident alert; skipping email dispatch.")),
                        "Expected warning log message when no recipients are provided");
            } finally {
                logger.removeHandler(handler);
            }

            mockedTransport.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("Handles empty or null recipient list safely without errors (alias)")
    public void testSendIncidentAlertEmptyRecipients() {
        testSendIncidentAlert_NoRecipients();
    }

    @Test
    @DisplayName("Integration: EmailNotificationService builds correct triage URL using IncidentWebServer#getPort()")
    public void testEmailNotificationServiceWithIncidentWebServerIntegration() throws Exception {
        System.setProperty("incident.web.port", "0");
        IncidentWebServer server = IncidentWebServer.create();
        server.start();
        try {
            int port = server.getPort();
            assertTrue(port > 0, "Server port should be bound to a positive port");

            try (MockedStatic<Transport> mockedTransport = Mockito.mockStatic(Transport.class)) {
                EmailNotificationService service = new EmailNotificationService();
                Developer dev = new Developer(10, "Dev Integrator", "integrator@example.com", 4, true);
                IncidentReport incident = new IncidentReport(
                        "inc-404",
                        "404 Spike",
                        "Sudden spike in 404 responses",
                        3,
                        "Route /api/v1/auth is missing",
                        List.of()
                );

                String expectedUrl = "http://localhost:" + port + "/incident?id=inc-404";
                assertEquals(expectedUrl, EmailNotificationService.buildTriageUrl(server, incident));

                service.sendIncidentAlert(List.of(dev), incident, server);

                ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
                mockedTransport.verify(() -> Transport.send(messageCaptor.capture()), Mockito.times(1));

                Message sentMessage = messageCaptor.getValue();
                assertNotNull(sentMessage);
                String body = sentMessage.getContent().toString();
                assertTrue(body.contains(expectedUrl), "Email body should contain triage URL pointing to server port: " + expectedUrl);
            }
        } finally {
            server.stop();
        }
    }
}
