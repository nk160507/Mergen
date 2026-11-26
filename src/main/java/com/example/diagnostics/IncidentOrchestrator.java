package com.example.diagnostics;

import com.example.database.Developer;
import com.example.database.DeveloperRepository;
import com.example.database.ErrorHistoryDao;
import com.example.database.IncidentNotificationDao;
import com.example.parser.LogParser;
import com.example.util.EmailNotificationService;
import com.example.util.IncidentRouteHandler;
import com.example.util.IncidentWebServer;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Coordinates the full automated incident triage workflow:
 * <ul>
 *   <li>Step 1: Collects diagnostic context, normalizes error signature, and checks MySQL {@code error_history} for recurrence.</li>
 *   <li>Step 2: Calls {@link LlmSeverityClassifier} (Google Gemini) to determine severity and suspected components.</li>
 *   <li>Step 3: Queries {@link DeveloperRepository} (MySQL) for eligible active engineers matching the seniority threshold.</li>
 *   <li>Step 4: Ensures {@link IncidentWebServer} is active, registers the report, and builds the triage URL.</li>
 *   <li>Step 5: Invokes {@link EmailNotificationService} to dispatch HTML alert notifications and logs them in {@code incident_notifications}.</li>
 * </ul>
 */
public class IncidentOrchestrator {
    private static final Logger LOGGER = Logger.getLogger(IncidentOrchestrator.class.getName());

    private final LlmSeverityClassifier llmClassifier;
    private final DeveloperRepository developerRepository;
    private final IncidentWebServer webServer;
    private final EmailNotificationService emailService;
    private final ErrorHistoryDao errorHistoryDao;
    private final IncidentNotificationDao incidentNotificationDao;

    /**
     * DTO containing the complete results of a diagnostic orchestration run.
     */
    public record OrchestrationResult(
            IncidentReport incidentReport,
            List<Developer> eligibleDevelopers,
            String triageUrl,
            int severityLevel,
            boolean serverRunning,
            boolean emailDispatched,
            List<String> executionLog
    ) {}

    public IncidentOrchestrator() {
        this(
            new LlmSeverityClassifier(),
            new DeveloperRepository(),
            IncidentWebServer.create(),
            new EmailNotificationService(),
            new ErrorHistoryDao(),
            new IncidentNotificationDao()
        );
    }

    public IncidentOrchestrator(
            LlmSeverityClassifier llmClassifier,
            DeveloperRepository developerRepository,
            IncidentWebServer webServer,
            EmailNotificationService emailService) {
        this(llmClassifier, developerRepository, webServer, emailService, new ErrorHistoryDao(), new IncidentNotificationDao());
    }

    public IncidentOrchestrator(
            LlmSeverityClassifier llmClassifier,
            DeveloperRepository developerRepository,
            IncidentWebServer webServer,
            EmailNotificationService emailService,
            ErrorHistoryDao errorHistoryDao) {
        this(llmClassifier, developerRepository, webServer, emailService, errorHistoryDao, new IncidentNotificationDao());
    }

    public IncidentOrchestrator(
            LlmSeverityClassifier llmClassifier,
            DeveloperRepository developerRepository,
            IncidentWebServer webServer,
            EmailNotificationService emailService,
            ErrorHistoryDao errorHistoryDao,
            IncidentNotificationDao incidentNotificationDao) {
        this.llmClassifier = llmClassifier != null ? llmClassifier : new LlmSeverityClassifier();
        this.developerRepository = developerRepository != null ? developerRepository : new DeveloperRepository();
        this.webServer = webServer != null ? webServer : IncidentWebServer.create();
        this.emailService = emailService != null ? emailService : new EmailNotificationService();
        this.errorHistoryDao = errorHistoryDao != null ? errorHistoryDao : new ErrorHistoryDao();
        this.incidentNotificationDao = incidentNotificationDao != null ? incidentNotificationDao : new IncidentNotificationDao();
    }

    public IncidentWebServer getWebServer() {
        return webServer;
    }

    public DeveloperRepository getDeveloperRepository() {
        return developerRepository;
    }

    public LlmSeverityClassifier getLlmClassifier() {
        return llmClassifier;
    }

    public EmailNotificationService getEmailService() {
        return emailService;
    }

    public ErrorHistoryDao getErrorHistoryDao() {
        return errorHistoryDao;
    }

    public IncidentNotificationDao getIncidentNotificationDao() {
        return incidentNotificationDao;
    }

    /**
     * Convenience overload for running diagnostics with default progress reporting.
     */
    public OrchestrationResult runDiagnostics(DiagnosticContext context) {
        return runDiagnostics(context, null);
    }

    /**
     * Executes the 5-step incident triage orchestration pipeline.
     *
     * @param context          the diagnostic context containing error and log information
     * @param progressCallback optional callback for receiving real-time step notifications
     * @return the aggregated {@link OrchestrationResult}
     */
    public OrchestrationResult runDiagnostics(DiagnosticContext context, BiConsumer<String, String> progressCallback) {
        List<String> executionLog = new ArrayList<>();
        BiConsumer<String, String> reporter = (step, msg) -> {
            String logEntry = "[" + step + "] " + msg;
            executionLog.add(logEntry);
            LOGGER.info(logEntry);
            if (progressCallback != null) {
                progressCallback.accept(step, msg);
            }
        };

        // -------------------------------------------------------------
        // Step 1: Collect Context & Check error_history for Recurrence
        // -------------------------------------------------------------
        reporter.accept("STEP 1/5", "Collecting diagnostic context from recent logs and exceptions...");
        DiagnosticContext ctx = context != null ? context : new DiagnosticContext(
                Instant.now(),
                "SystemWatchdog",
                "No active stack trace captured",
                "Normal system operational logs"
        );
        reporter.accept("STEP 1/5", "Context assembled for module: " + ctx.sourceModule());

        // Extract or compute normalized error signature
        String rawErrorToSign = (ctx.stackTrace() != null && !ctx.stackTrace().isBlank())
                ? ctx.stackTrace()
                : ctx.recentSystemLogs();
        String signature = ctx.normalizedSignature();
        if (signature == null || signature.isBlank()) {
            signature = LogParser.generateNormalizedSignature(rawErrorToSign);
        }

        // Check MySQL error_history table before running LLM triage
        ErrorHistoryDao.ErrorSignatureStatus sigStatus = errorHistoryDao.checkAndRecordError(
                rawErrorToSign,
                ctx.sourceModule(),
                signature
        );

        boolean isRecurring = sigStatus.isRecurring();
        int occurrenceCount = sigStatus.getOccurrenceCount();

        if (isRecurring) {
            reporter.accept("STEP 1/5", "⚠️ RECURRING ERROR DETECTED! Signature matches prior incidents in error_history. Total occurrences: " + occurrenceCount);
        } else {
            reporter.accept("STEP 1/5", "Error signature recorded in error_history (First occurrence). Signature: " + signature);
        }

        // Update context with recurrence flag & count
        ctx = new DiagnosticContext(
                ctx.timestamp(),
                ctx.sourceModule(),
                ctx.stackTrace(),
                ctx.recentSystemLogs(),
                isRecurring,
                occurrenceCount,
                signature
        );

        // -------------------------------------------------------------
        // Step 2: LLM Severity Classification & Component Ranking
        // -------------------------------------------------------------
        reporter.accept("STEP 2/5", "Invoking LlmSeverityClassifier via Google Gemini...");
        LlmSeverityClassifier.ClassificationResult classification = null;
        try {
            classification = llmClassifier.inferDiagnosis(ctx);
        } catch (Exception ignored) {}
        if (classification == null) {
            classification = llmClassifier.classify(ctx);
        }
        if (classification == null) {
            classification = LlmSeverityClassifier.ClassificationResult.fallback();
        }

        int severity = classification.getSeverityLevel();
        if (severity < 1 || severity > 5) {
            severity = 3; // Baseline safe fallback
            reporter.accept("STEP 2/5", "LLM returned uncalibrated severity; default calibrated to 3.");
        } else {
            reporter.accept("STEP 2/5", "Classified incident severity level: " + severity + "/5");
        }

        List<SuspectedComponent> components = new ArrayList<>();
        if (classification.getSuspectedComponents() != null) {
            for (LlmSeverityClassifier.SuspectedComponent sc : classification.getSuspectedComponents()) {
                components.add(new SuspectedComponent(sc.getComponentName(), sc.getProbability(), sc.getReason()));
            }
        }

        // Construct IncidentReport
        String incidentId = "inc-" + UUID.randomUUID().toString().substring(0, 8);
        String titlePrefix = isRecurring ? "[RECURRING x" + occurrenceCount + "] " : "";
        String title = titlePrefix + "Incident in " + ctx.sourceModule() + " [Severity " + severity + "]";

        String summary = null;
        if (classification.getSummary() != null && !classification.getSummary().isBlank()
                && !classification.getSummary().toLowerCase().contains("unavailable")
                && !classification.getSummary().toLowerCase().contains("offline")) {
            summary = classification.getSummary();
        } else {
            LlmSeverityClassifier.ClassificationResult syn = null;
            try {
                syn = llmClassifier.synthesizeGeminiAssessment(ctx);
            } catch (Exception ignored) {}
            if (syn != null && syn.getSummary() != null) {
                summary = syn.getSummary();
                if (components.isEmpty() && syn.getSuspectedComponents() != null) {
                    for (LlmSeverityClassifier.SuspectedComponent sc : syn.getSuspectedComponents()) {
                        components.add(new SuspectedComponent(sc.getComponentName(), sc.getProbability(), sc.getReason()));
                    }
                }
            } else if (classification.getSummary() != null) {
                summary = classification.getSummary();
            } else {
                summary = "Critical diagnostic incident detected in " + ctx.sourceModule() + ".";
            }
        }
        if (components.isEmpty()) {
            components.add(new SuspectedComponent("CoreEngine", 0.70, "Primary module indicated in context log traces"));
        }
        reporter.accept("STEP 2/5", "Identified " + components.size() + " suspected components.");

        if (isRecurring) {
            summary = "[Recurring Error x" + occurrenceCount + "] " + summary;
        }

        String description = "Normalized Error Signature:\n" + signature + "\n\n"
                + "Recurrence Status: " + (isRecurring ? "RECURRING (Observed " + occurrenceCount + " times)" : "First Occurrence") + "\n\n"
                + "Stack Trace:\n" + ctx.stackTrace() + "\n\nRecent System Logs:\n" + ctx.recentSystemLogs();

        IncidentReport report = new IncidentReport(
                incidentId,
                title,
                summary,
                severity,
                description,
                components,
                isRecurring,
                occurrenceCount,
                signature
        );

        // -------------------------------------------------------------
        // Step 3: Query Eligible Developers in MySQL
        // -------------------------------------------------------------
        reporter.accept("STEP 3/5", "Querying MySQL DeveloperRepository for active engineers with seniority >= " + severity + "...");
        List<Developer> eligibleDevs;
        try {
            eligibleDevs = developerRepository.findEligibleRecipients(severity);
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Error querying developer repository", ex);
            eligibleDevs = Collections.emptyList();
        }
        reporter.accept("STEP 3/5", "Matched " + eligibleDevs.size() + " eligible active on-call engineer(s).");

        // -------------------------------------------------------------
        // Step 4: Ensure IncidentWebServer is running & Build Triage URL
        // -------------------------------------------------------------
        reporter.accept("STEP 4/5", "Ensuring IncidentWebServer is running...");
        boolean serverRunning = false;
        try {
            if (!webServer.isRunning()) {
                webServer.start();
            }
            serverRunning = true;
        } catch (Exception e) {
            reporter.accept("STEP 4/5", "Web server initialization alert: " + e.getMessage());
        }

        // Register the report into the web route handler
        IncidentRouteHandler.registerIncident(report);
        String triageUrl = EmailNotificationService.buildTriageUrl(webServer, report);
        reporter.accept("STEP 4/5", "Incident registered at triage URL: " + triageUrl);

        // -------------------------------------------------------------
        // Step 5: Dispatch Alerts via EmailNotificationService & Log in MySQL
        // -------------------------------------------------------------
        reporter.accept("STEP 5/5", "Dispatching alert emails to matched developers...");
        boolean emailSuccess = false;
        try {
            emailService.sendIncidentAlert(eligibleDevs, report, triageUrl);
            emailSuccess = true;
            for (Developer dev : eligibleDevs) {
                incidentNotificationDao.recordNotification(report.getId(), dev.getId(), "SENT");
            }
            reporter.accept("STEP 5/5", "Alert email dispatch completed successfully (" + eligibleDevs.size() + " developer notification records saved).");
        } catch (Exception e) {
            reporter.accept("STEP 5/5", "Email dispatch warning: " + e.getMessage());
            for (Developer dev : eligibleDevs) {
                incidentNotificationDao.recordNotification(report.getId(), dev.getId(), "FAILED");
            }
        }

        reporter.accept("COMPLETE", "Incident " + incidentId + " triage workflow finished successfully.");

        return new OrchestrationResult(
                report,
                eligibleDevs,
                triageUrl,
                severity,
                serverRunning,
                emailSuccess,
                executionLog
        );
    }
}
