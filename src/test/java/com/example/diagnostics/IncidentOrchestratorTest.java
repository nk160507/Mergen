package com.example.diagnostics;

import com.example.database.Developer;
import com.example.database.DeveloperRepository;
import com.example.util.EmailNotificationService;
import com.example.util.IncidentRouteHandler;
import com.example.util.IncidentWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class IncidentOrchestratorTest {
    private static IncidentWebServer webServer;

    @BeforeAll
    public static void setUp() throws IOException {
        System.setProperty("incident.web.port", "0");
        webServer = IncidentWebServer.create();
        webServer.start();
    }

    @AfterAll
    public static void tearDown() {
        if (webServer != null) {
            webServer.stop();
        }
    }

    @Test
    @DisplayName("Executes full 5-step triage workflow and registers report")
    public void testFullOrchestrationWorkflow() {
        LlmSeverityClassifier mockLlm = mock(LlmSeverityClassifier.class);
        DeveloperRepository mockRepo = mock(DeveloperRepository.class);
        EmailNotificationService mockEmail = mock(EmailNotificationService.class);

        LlmSeverityClassifier.ClassificationResult mockResult = new LlmSeverityClassifier.ClassificationResult();
        // Use reflection or create a sub-mock if setters are private
        // Let's check LlmSeverityClassifier.ClassificationResult structure:
        // severity_level, summary, suspected_components
        // But classify can return mockResult or fallback
        when(mockLlm.classify(any(DiagnosticContext.class))).thenReturn(LlmSeverityClassifier.ClassificationResult.fallback());

        List<Developer> mockDevs = List.of(
                new Developer(1, "Senior Dev", "senior@example.com", 4, true),
                new Developer(2, "Lead Architect", "lead@example.com", 5, true)
        );
        when(mockRepo.findEligibleRecipients(anyInt())).thenReturn(mockDevs);

        IncidentOrchestrator orchestrator = new IncidentOrchestrator(mockLlm, mockRepo, webServer, mockEmail);

        DiagnosticContext ctx = new DiagnosticContext(
                Instant.now(),
                "OrderService",
                "NullPointerException in PaymentGateway",
                "Connection timeout after 30000ms"
        );

        List<String> stepsReported = new ArrayList<>();
        IncidentOrchestrator.OrchestrationResult result = orchestrator.runDiagnostics(ctx, (step, msg) -> {
            stepsReported.add(step);
        });

        assertNotNull(result, "Result must not be null");
        assertNotNull(result.incidentReport(), "IncidentReport must be generated");
        assertEquals(3, result.severityLevel(), "Fallback severity should calibrate to 3");
        assertEquals(2, result.eligibleDevelopers().size());
        assertTrue(result.serverRunning());
        assertTrue(result.emailDispatched());
        assertTrue(result.triageUrl().contains("/incident?id=" + result.incidentReport().getId()));

        // Verify registration in web handler
        IncidentReport registered = IncidentRouteHandler.getIncident(result.incidentReport().getId());
        assertNotNull(registered, "Report must be registered in IncidentRouteHandler");
        assertEquals(result.incidentReport().getId(), registered.getId());

        // Verify email dispatch invoked
        verify(mockEmail, times(1)).sendIncidentAlert(eq(mockDevs), eq(result.incidentReport()), eq(result.triageUrl()));

        // Verify all 5 steps reported
        assertTrue(stepsReported.contains("STEP 1/5"));
        assertTrue(stepsReported.contains("STEP 2/5"));
        assertTrue(stepsReported.contains("STEP 3/5"));
        assertTrue(stepsReported.contains("STEP 4/5"));
        assertTrue(stepsReported.contains("STEP 5/5"));
    }

    @Test
    @DisplayName("Handles null context gracefully with watchdog defaults")
    public void testNullContextHandling() {
        LlmSeverityClassifier mockLlm = mock(LlmSeverityClassifier.class);
        DeveloperRepository mockRepo = mock(DeveloperRepository.class);
        EmailNotificationService mockEmail = mock(EmailNotificationService.class);

        when(mockLlm.classify(any())).thenReturn(LlmSeverityClassifier.ClassificationResult.fallback());
        when(mockRepo.findEligibleRecipients(anyInt())).thenReturn(List.of());

        IncidentOrchestrator orchestrator = new IncidentOrchestrator(mockLlm, mockRepo, webServer, mockEmail);

        IncidentOrchestrator.OrchestrationResult result = orchestrator.runDiagnostics(null);

        assertNotNull(result);
        assertNotNull(result.incidentReport());
        assertTrue(result.incidentReport().getTitle().contains("SystemWatchdog"));
    }
}
