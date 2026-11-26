package com.example.parser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Utility for parsing application log files, extracting stack traces,
 * and generating normalized error signatures stripped of timestamps and line numbers.
 */
public class LogParser {

    // Regex patterns for timestamps
    private static final Pattern BRACKETED_TIMESTAMP = Pattern.compile(
            "\\[\\s*\\d{4}[-/.]\\d{2}[-/.]\\d{2}[^\\]]*\\]|\\[\\s*\\d{2}:\\d{2}:\\d{2}[^\\]]*\\]"
    );
    private static final Pattern ISO_DATE_TIME = Pattern.compile(
            "\\b\\d{4}[-/.]\\d{2}[-/.]\\d{2}(?:[ T]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d+)?(?:Z|[+-]\\d{2}:?\\d{2})?)?\\b"
    );
    private static final Pattern TIME_ONLY = Pattern.compile(
            "\\b\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d+)?\\b"
    );
    private static final Pattern SYSLOG_TIMESTAMP = Pattern.compile(
            "\\b(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\\s+\\d{1,2}\\s+\\d{2}:\\d{2}:\\d{2}\\b"
    );

    // Regex patterns for line numbers and memory addresses
    // Java stack trace line numbers: (MyClass.java:42) -> (MyClass.java)
    private static final Pattern STACK_LINE_NUMBER = Pattern.compile(
            "\\(\\s*([A-Za-z0-9_$]+\\.[a-zA-Z]+)\\s*:\\s*\\d+\\s*\\)"
    );
    // Compiler error line numbers: MyClass.java:15: error: -> MyClass.java: error:
    private static final Pattern COMPILER_LINE_NUMBER = Pattern.compile(
            "(:\\d+:\\s*(?:error:)?)", Pattern.CASE_INSENSITIVE
    );
    // Explicit line number phrases: "at line 42", "line: 123", "line 123"
    private static final Pattern PHRASE_LINE_NUMBER = Pattern.compile(
            "(?i)\\bline\\s*:?\\s*\\d+\\b"
    );
    // Memory hex addresses: @7f8a9b1c, 0x7ffd9b8a
    private static final Pattern MEMORY_HEX = Pattern.compile(
            "@[0-9a-fA-F]{6,16}\\b|0x[0-9a-fA-F]+\\b"
    );

    // Dynamic thread names in brackets: [main], [worker-1], [pool-1-thread-2]
    private static final Pattern THREAD_NAME = Pattern.compile(
            "\\[[^\\]]*(?:thread|worker|main|exec|task|pool|io|client|server|nio)[^\\]]*\\]|\\[[\\w\\-.]+\\]",
            Pattern.CASE_INSENSITIVE
    );

    // Common log level prefixes: "[ERROR] ", "ERROR: ", "SEVERE: "
    private static final Pattern LOG_LEVEL_PREFIX = Pattern.compile(
            "^(?:\\[?(?:ERROR|WARN|INFO|DEBUG|TRACE|SEVERE|FATAL|CRITICAL)\\]?\\s*[:\\-]?\\s*)+",
            Pattern.CASE_INSENSITIVE
    );

    // Optional logger name prefix before dash: "com.example.Service - "
    private static final Pattern LOGGER_NAME_PREFIX = Pattern.compile(
            "^[\\w$.-]+\\s*[-:]\\s*(?=[A-Za-z0-9_$.]+(?:Exception|Error)|error:)"
    );

    // Maximum length for the normalized signature to safely fit in DB column (VARCHAR(500))
    private static final int MAX_SIGNATURE_LENGTH = 480;

    /**
     * Cleans a raw stack trace or log entry by stripping timestamps and line numbers
     * to produce a stable, normalized error signature for deduplication and recurrence checking.
     *
     * @param rawLogOrStackTrace the raw error log or stack trace text
     * @return a normalized error signature
     */
    public static String generateNormalizedSignature(String rawLogOrStackTrace) {
        if (rawLogOrStackTrace == null || rawLogOrStackTrace.isBlank()) {
            return "UNKNOWN_ERROR_SIGNATURE";
        }

        String cleaned = rawLogOrStackTrace;

        // 1. Strip timestamps
        cleaned = BRACKETED_TIMESTAMP.matcher(cleaned).replaceAll("");
        cleaned = ISO_DATE_TIME.matcher(cleaned).replaceAll("");
        cleaned = TIME_ONLY.matcher(cleaned).replaceAll("");
        cleaned = SYSLOG_TIMESTAMP.matcher(cleaned).replaceAll("");

        // 2. Strip line numbers
        cleaned = STACK_LINE_NUMBER.matcher(cleaned).replaceAll("($1)");
        cleaned = COMPILER_LINE_NUMBER.matcher(cleaned).replaceAll(": error: ");
        cleaned = PHRASE_LINE_NUMBER.matcher(cleaned).replaceAll("line");

        // 3. Strip thread names and memory addresses
        cleaned = THREAD_NAME.matcher(cleaned).replaceAll("");
        cleaned = MEMORY_HEX.matcher(cleaned).replaceAll("@hash");

        // 4. Process lines: clean prefixes, keep stack traces and exception messages
        String[] lines = cleaned.split("\\r?\\n");
        StringBuilder signatureBuilder = new StringBuilder();

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            // Strip logger/level prefixes unless it is a stack frame line
            if (!trimmed.startsWith("at ") && !trimmed.startsWith("Caused by:")) {
                trimmed = LOG_LEVEL_PREFIX.matcher(trimmed).replaceFirst("");
                trimmed = LOGGER_NAME_PREFIX.matcher(trimmed).replaceFirst("");
            }
            // Collapse multiple spaces
            trimmed = trimmed.replaceAll("\\s+", " ").trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            // Keep key stack trace elements: exception class, message, 'at ...', 'Caused by:...'
            if (trimmed.contains("Exception") || trimmed.contains("Error")
                    || trimmed.startsWith("at ") || trimmed.startsWith("Caused by:")
                    || trimmed.contains(": error:") || signatureBuilder.length() == 0) {
                if (signatureBuilder.length() > 0) {
                    signatureBuilder.append("\n");
                }
                signatureBuilder.append(trimmed);
            }
        }

        // Fallback if no specific error keywords were captured
        if (signatureBuilder.length() == 0) {
            for (String line : lines) {
                String trimmed = line.trim().replaceAll("\\s+", " ");
                if (!trimmed.isEmpty()) {
                    if (signatureBuilder.length() > 0) signatureBuilder.append("\n");
                    signatureBuilder.append(trimmed);
                }
            }
        }

        String signature = signatureBuilder.toString().trim();
        if (signature.isEmpty()) {
            signature = "UNKNOWN_ERROR_SIGNATURE";
        }

        // Enforce maximum length safe for VARCHAR(500)
        if (signature.length() > MAX_SIGNATURE_LENGTH) {
            String hash = computeSha256Prefix(signature, 12);
            signature = signature.substring(0, MAX_SIGNATURE_LENGTH - 15) + "#" + hash;
        }

        return signature;
    }

    /**
     * Recursively scans an external application directory or file for log files (*.log, *.txt, *.err, *.out).
     *
     * @param targetDirOrFile target directory or single file
     * @return list of matching files sorted with newest first
     */
    public static List<File> scanLogFiles(File targetDirOrFile) {
        if (targetDirOrFile == null || !targetDirOrFile.exists()) {
            return Collections.emptyList();
        }

        if (targetDirOrFile.isFile()) {
            return List.of(targetDirOrFile);
        }

        List<File> matchedFiles = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(targetDirOrFile.toPath(), 4)) {
            stream.filter(Files::isRegularFile)
                  .map(Path::toFile)
                  .filter(f -> {
                      String name = f.getName().toLowerCase();
                      return name.endsWith(".log") || name.endsWith(".txt")
                              || name.endsWith(".err") || name.endsWith(".out")
                              || name.endsWith(".trace");
                  })
                  .sorted((f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()))
                  .forEach(matchedFiles::add);
        } catch (IOException e) {
            // Return whatever files were discovered
        }

        return matchedFiles;
    }

    /**
     * Reads the entire content of a log file safely.
     *
     * @param file the log file to read
     * @return file content as String
     * @throws IOException on I/O failure
     */
    public static String readLogFile(File file) throws IOException {
        try {
            return Files.readString(file.toPath(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return Files.readString(file.toPath(), StandardCharsets.ISO_8859_1);
        }
    }

    /**
     * Parses the content of a log file and extracts discrete error records or stack traces.
     *
     * @param content    log file textual content
     * @param sourceName name of the source log file
     * @return list of extracted {@link ErrorRecord} objects with normalized signatures
     */
    public static List<ErrorRecord> parseLogContent(String content, String sourceName) {
        List<ErrorRecord> records = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return records;
        }

        String[] lines = content.split("\\r?\\n");
        StringBuilder currentBlock = new StringBuilder();
        String currentCategory = "General";
        int currentLineNumber = -1;
        boolean inStackTrace = false;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();

            boolean isExceptionHeader = isErrorOrExceptionLine(trimmed);
            boolean isStackFrame = trimmed.startsWith("at ") || trimmed.startsWith("Caused by:");

            if (isExceptionHeader) {
                // If we already had an active error block, flush it
                if (currentBlock.length() > 0) {
                    records.add(buildRecord(sourceName, currentLineNumber, currentBlock.toString(), currentCategory));
                    currentBlock.setLength(0);
                }
                currentBlock.append(line).append("\n");
                currentCategory = categorizeException(trimmed);
                currentLineNumber = i + 1;
                inStackTrace = true;
            } else if (inStackTrace && (isStackFrame || trimmed.startsWith("...") || trimmed.contains("error:"))) {
                currentBlock.append(line).append("\n");
            } else if (isCompilerError(trimmed)) {
                if (currentBlock.length() > 0) {
                    records.add(buildRecord(sourceName, currentLineNumber, currentBlock.toString(), currentCategory));
                    currentBlock.setLength(0);
                }
                currentBlock.append(line).append("\n");
                currentCategory = "Compilation Error";
                currentLineNumber = i + 1;
                inStackTrace = false;
            } else {
                if (inStackTrace) {
                    // Stack trace ended
                    if (currentBlock.length() > 0) {
                        records.add(buildRecord(sourceName, currentLineNumber, currentBlock.toString(), currentCategory));
                        currentBlock.setLength(0);
                    }
                    inStackTrace = false;
                }
            }
        }

        // Flush remaining block
        if (currentBlock.length() > 0) {
            records.add(buildRecord(sourceName, currentLineNumber, currentBlock.toString(), currentCategory));
        }

        // If no explicit structured stack traces were discovered, check if raw error lines exist
        if (records.isEmpty()) {
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                if (line.contains("ERROR") || line.contains("Exception") || line.contains("SEVERE") || line.contains("FATAL")) {
                    records.add(buildRecord(sourceName, i + 1, line, categorizeException(line)));
                }
            }
        }

        return records;
    }

    private static boolean isErrorOrExceptionLine(String line) {
        return line.contains("Exception") || line.contains("Error")
                || line.matches("(?i).*\\b(SEVERE|FATAL|ERROR)\\b.*");
    }

    private static boolean isCompilerError(String line) {
        return line.contains(": error:") || line.matches("^[\\w$.]+:\\d+:\\s*error:.*");
    }

    private static String categorizeException(String line) {
        if (line.contains("NullPointerException")) return "Null Pointer";
        if (line.contains("SQLException")) return "Database Error";
        if (line.contains("ClassNotFoundException") || line.contains("NoClassDefFoundError")) return "Missing Class";
        if (line.contains("TimeoutException") || line.contains("SocketTimeoutException")) return "Network Timeout";
        if (line.contains("IllegalArgumentException")) return "Illegal Argument";
        if (line.contains("cannot find symbol")) return "Missing Symbol";
        if (line.contains("incompatible types")) return "Type Mismatch";
        return "Runtime Error";
    }

    private static ErrorRecord buildRecord(String sourceName, int lineNumber, String rawMessage, String category) {
        String normalizedSignature = generateNormalizedSignature(rawMessage);
        String explanation = ErrorParser.generateExplanation(category, rawMessage);
        return new ErrorRecord(
                sourceName,
                lineNumber,
                rawMessage.trim(),
                category,
                explanation,
                normalizedSignature,
                false,
                1
        );
    }

    private static String computeSha256Prefix(String input, int length) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.substring(0, Math.min(length, hexString.length()));
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
