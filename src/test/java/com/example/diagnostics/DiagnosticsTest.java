package com.example.diagnostics;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link DiagnosticContext} and {@link LlmSeverityClassifier}.
 */
public class DiagnosticsTest {

    @Test
    public void testDiagnosticContextCreation() {
        Instant now = Instant.now();
        DiagnosticContext ctx = new DiagnosticContext(now, "ModuleA", "stacktrace", "system logs");
        assertEquals(now, ctx.timestamp());
        assertEquals("ModuleA", ctx.sourceModule());
        assertEquals("stacktrace", ctx.stackTrace());
        assertEquals("system logs", ctx.recentSystemLogs());
    }

    @Test
    public void testLlmSeverityClassifierFallback() {
        // Assuming no LLM is running on localhost:11434, the classifier should fall back.
        DiagnosticContext ctx = new DiagnosticContext(Instant.now(), "test", "stack", "logs");
        LlmSeverityClassifier classifier = new LlmSeverityClassifier();
        LlmSeverityClassifier.ClassificationResult result = classifier.classify(ctx);
        assertEquals(0, result.getSeverityLevel());
        assertNotNull(result.getSummary());
        assertTrue(result.getSummary().toLowerCase().contains("offline") || result.getSummary().toLowerCase().contains("unavailable"));
        assertTrue(result.getSuspectedComponents().isEmpty());
    }
}
