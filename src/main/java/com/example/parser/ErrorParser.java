package com.example.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses raw javac error messages into {@link ErrorRecord} instances.
 */
public class ErrorParser {
    // Example javac error line (single‑line):
    // Main.java:15: error: incompatible types: String cannot be converted to int
    // When the compiler emits multi‑line messages (e.g., "cannot find symbol"),
    // the first line still follows the same "file:line: error:" pattern.
    private static final Pattern FIRST_LINE_PATTERN = Pattern.compile(
            "^(?<file>[^:]+):(?<line>\\d+):\\s+error:\\s+(?<msg>.+)$"
    );

    /**
     * Parses a raw {@code javac} error output (single‑line or multi‑line).
     *
     * @param rawErrorLine the complete compiler error output (may contain newlines)
     * @return an {@link ErrorRecord} representing the parsed error
     */
    public static ErrorRecord parse(String rawErrorLine) {
        // Split the output into the first line (which contains the file & line) and the rest.
        String[] parts = rawErrorLine.split("\\n", 2);
        String firstLine = parts[0].trim();
        Matcher matcher = FIRST_LINE_PATTERN.matcher(firstLine);
        if (!matcher.matches()) {
            return new ErrorRecord(
                    "unknown",
                    -1,
                    rawErrorLine,
                    "Unknown",
                    "Unable to parse the compiler error line."
            );
        }
        String file = matcher.group("file");
        int line = Integer.parseInt(matcher.group("line"));
        // The full message includes everything after the "error:" token, possibly spanning multiple lines.
        String message;
        if (parts.length > 1) {
            // Combine the captured part of the first line with the remaining lines.
            message = matcher.group("msg") + "\n" + parts[1];
        } else {
            message = matcher.group("msg");
        }
        String category = categorize(message);
        String explanation = generateExplanation(category, message);
        return new ErrorRecord(file, line, message, category, explanation);
    }

    private static String categorize(String message) {
        String lower = message.toLowerCase();
        if (lower.contains("cannot find symbol") || lower.contains("cannot resolve")) {
            return "Missing Symbol";
        }
        if (lower.contains("incompatible types")) {
            return "Type Mismatch";
        }
        if (lower.contains("syntax error") || lower.contains("expected")) {
            return "Syntax";
        }
        return "General";
    }

    /**
     * Generates a plain-text explanation of common compiler errors.
     */
    public static String generateExplanation(String category, String message) {
        String lower = message.toLowerCase();
        if (lower.contains("incompatible types")) {
            return "Type Mismatch: An assignment or argument passing was attempted with an incompatible data type (e.g., assigning a String to an int). "
                    + "To resolve, convert the type explicitly (e.g. Integer.parseInt(...)) or update the variable declaration.";
        }
        if (lower.contains("cannot find symbol") || lower.contains("cannot resolve")) {
            return "Unresolved Symbol: The Java compiler cannot locate the referenced class, method, or variable. "
                    + "Check for missing imports, verify identifier spelling, and ensure required dependencies are present on the classpath.";
        }
        if (lower.contains("expected") || lower.contains("syntax error")) {
            return "Syntax Error: Java syntax rules were violated. Check for missing punctuation (such as ';', ')', or '}') or misplaced keywords.";
        }
        if (lower.contains("package does not exist")) {
            return "Missing Package: The specified package cannot be located on the build classpath. Verify that the dependency is declared in pom.xml.";
        }
        if (lower.contains("nullpointerexception") || lower.contains("null pointer")) {
            return "Null Pointer Dereference: An object reference was evaluated as null when attempting to access a method or property. Add null guards before dereferencing.";
        }
        if (lower.contains("sqlexception") || lower.contains("access denied")) {
            return "Database Authentication / SQL Error: Database operation failed. Check connection credentials, user permissions, and ensure MySQL is active.";
        }
        if (lower.contains("hikaripool") || lower.contains("connection pool") || lower.contains("timeout")) {
            return "Connection Pool Exhaustion: All connections in HikariCP pool are currently leased or blocked. Review connection lifecycle and ensure all connections are closed.";
        }
        return "Compiler / Runtime Diagnostic: An anomaly was reported during execution analysis. Inspect stack trace and review relevant source lines.";
    }
}
