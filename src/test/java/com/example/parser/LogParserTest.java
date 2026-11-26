package com.example.parser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class LogParserTest {

    @Test
    @DisplayName("Normalizes stack trace by stripping timestamps and line numbers")
    public void testNormalizeSignatureStripsTimestampsAndLineNumbers() {
        String trace1 = """
            2026-10-30 20:04:51,123 [main] ERROR com.example.AuthService - java.lang.NullPointerException: Token verification failed at line 42
                at com.example.AuthService.verify(AuthService.java:42)
                at com.example.Filter.doFilter(Filter.java:108)
            """;

        String trace2 = """
            2026-10-31 08:15:22,999 [worker-1] ERROR com.example.AuthService - java.lang.NullPointerException: Token verification failed at line 99
                at com.example.AuthService.verify(AuthService.java:99)
                at com.example.Filter.doFilter(Filter.java:214)
            """;

        String sig1 = LogParser.generateNormalizedSignature(trace1);
        String sig2 = LogParser.generateNormalizedSignature(trace2);

        assertNotNull(sig1);
        assertNotNull(sig2);
        // Verify timestamps are stripped
        assertFalse(sig1.contains("2026-10-30"), "Timestamp should be stripped");
        assertFalse(sig2.contains("2026-10-31"), "Timestamp should be stripped");
        // Verify line numbers are stripped
        assertFalse(sig1.contains(":42"), "Line numbers should be stripped");
        assertFalse(sig2.contains(":99"), "Line numbers should be stripped");
        assertTrue(sig1.contains("(AuthService.java)"));
        assertTrue(sig1.contains("(Filter.java)"));

        // Both traces should yield identical normalized signatures despite different timestamps and lines!
        assertEquals(sig1, sig2, "Identical errors with differing timestamps and line numbers must produce the same normalized signature");
    }

    @Test
    @DisplayName("Normalizes javac compiler errors by stripping line numbers")
    public void testNormalizeCompilerError() {
        String err1 = "Main.java:15: error: incompatible types: String cannot be converted to int";
        String err2 = "Main.java:88: error: incompatible types: String cannot be converted to int";

        String sig1 = LogParser.generateNormalizedSignature(err1);
        String sig2 = LogParser.generateNormalizedSignature(err2);

        assertNotNull(sig1);
        assertEquals(sig1, sig2, "Compiler errors on different lines should produce identical normalized signatures");
        assertFalse(sig1.contains(":15:"));
    }

    @Test
    @DisplayName("Scans directory for log files and extracts error records")
    public void testScanAndParseLogFiles(@TempDir Path tempDir) throws IOException {
        Path logFile1 = tempDir.resolve("server.log");
        String content = """
            2026-10-30 12:00:00 INFO Server started on port 8080
            2026-10-30 12:01:00 ERROR Database connection failed: java.sql.SQLException: Access denied for user
                at com.example.db.DatabaseConfig.getConnection(DatabaseConfig.java:35)
                at com.example.db.Repo.query(Repo.java:12)
            2026-10-30 12:02:00 INFO Heartbeat OK
            """;
        Files.writeString(logFile1, content);

        List<File> files = LogParser.scanLogFiles(tempDir.toFile());
        assertEquals(1, files.size());
        assertEquals("server.log", files.get(0).getName());

        List<ErrorRecord> records = LogParser.parseLogContent(content, "server.log");
        assertFalse(records.isEmpty());

        ErrorRecord rec = records.get(0);
        assertTrue(rec.getRawMessage().contains("java.sql.SQLException"));
        assertNotNull(rec.getNormalizedSignature());
        assertTrue(rec.getNormalizedSignature().contains("(DatabaseConfig.java)"));
    }
}
