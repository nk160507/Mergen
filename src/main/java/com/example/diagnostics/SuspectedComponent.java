package com.example.diagnostics;

/**
 * Simple DTO representing a component suspected to be related to an incident.
 */
public record SuspectedComponent(
        String name,
        double probability,
        String reasoning) {
    public String getName() { return name; }
    public double getProbability() { return probability; }
    public String getReasoning() { return reasoning; }
}
