package com.example.diagnostics;

import java.time.Instant;

/**
 * Holds contextual information about a diagnostic incident, including
 * normalized error signatures and recurrence detection tracking.
 */
public record DiagnosticContext(
        Instant timestamp,
        String sourceModule,
        String stackTrace,
        String recentSystemLogs,
        boolean isRecurring,
        int occurrenceCount,
        String normalizedSignature
) {
    /**
     * Backward-compatible constructor defaulting recurrence fields to first-time occurrence.
     */
    public DiagnosticContext(Instant timestamp, String sourceModule, String stackTrace, String recentSystemLogs) {
        this(timestamp, sourceModule, stackTrace, recentSystemLogs, false, 1, "");
    }
}
