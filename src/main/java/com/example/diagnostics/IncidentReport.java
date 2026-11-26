package com.example.diagnostics;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Simple DTO representing an incident report to be stored and emailed.
 * Uses a Java record with explicit JavaBeans getters for compatibility.
 */
public record IncidentReport(
        String id,
        String title,
        String summary,
        int severityLevel,
        String description,
        List<SuspectedComponent> components,
        boolean isRecurring,
        int occurrenceCount,
        String normalizedSignature) {

    public IncidentReport {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (components == null) {
            components = Collections.emptyList();
        }
    }

    // Overloaded constructors for backward compatibility
    public IncidentReport(String id, String title, String summary, int severityLevel, String description, List<SuspectedComponent> components) {
        this(id, title, summary, severityLevel, description, components, false, 1, "");
    }

    public IncidentReport(String title, String summary, int severityLevel, String description) {
        this(null, title, summary, severityLevel, description, Collections.emptyList(), false, 1, "");
    }

    public IncidentReport(String title, String summary, int severityLevel) {
        this(null, title, summary, severityLevel, null, Collections.emptyList(), false, 1, "");
    }

    public String getId() { return id; }
    public List<SuspectedComponent> getComponents() { return components; }
    public String getTitle() { return title; }
    public String getSummary() { return summary; }
    public int getSeverityLevel() { return severityLevel; }
    public String getDescription() { return description; }
    public boolean isRecurring() { return isRecurring; }
    public int getOccurrenceCount() { return occurrenceCount; }
    public String getNormalizedSignature() { return normalizedSignature; }
}
