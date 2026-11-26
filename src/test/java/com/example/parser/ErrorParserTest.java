package com.example.parser;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link ErrorParser}.
 */
public class ErrorParserTest {

    @Test
    public void testIncompatibleTypes() {
        String raw = "Main.java:15: error: incompatible types: String cannot be converted to int";
        ErrorRecord record = ErrorParser.parse(raw);
        assertEquals("Main.java", record.getFileName());
        assertEquals(15, record.getLineNumber());
        assertEquals("incompatible types: String cannot be converted to int", record.getRawMessage());
        assertEquals("Type Mismatch", record.getErrorCategory());
    }

    @Test
    public void testMissingSymbol() {
        String raw = "Util.java:42: error: cannot find symbol\n  symbol:   variable missingVar\n  location: class Util";
        ErrorRecord record = ErrorParser.parse(raw);
        assertEquals("Util.java", record.getFileName());
        assertEquals(42, record.getLineNumber());
        assertTrue(record.getRawMessage().toLowerCase().contains("cannot find symbol"));
        assertEquals("Missing Symbol", record.getErrorCategory());
    }

    @Test
    public void testSyntaxError() {
        String raw = "App.java:8: error: ';' expected";
        ErrorRecord record = ErrorParser.parse(raw);
        assertEquals("App.java", record.getFileName());
        assertEquals(8, record.getLineNumber());
        assertEquals("';' expected", record.getRawMessage());
        assertEquals("Syntax", record.getErrorCategory());
    }

    @Test
    public void testUnparseableLine() {
        String raw = "Some unrelated log line";
        ErrorRecord record = ErrorParser.parse(raw);
        assertEquals("unknown", record.getFileName());
        assertEquals(-1, record.getLineNumber());
        assertEquals("Unknown", record.getErrorCategory());
    }
}
