package com.example.parser;

/**
 * Data class representing an error record captured from build streams or log files.
 */
public class ErrorRecord {
    private final String fileName;
    private final int lineNumber;
    private final String rawMessage;
    private final String errorCategory;
    private final String plainExplanation;
    private final String normalizedSignature;
    private final boolean recurring;
    private final int frequencyCount;

    public ErrorRecord(String fileName, int lineNumber, String rawMessage, String errorCategory, String plainExplanation) {
        this(fileName, lineNumber, rawMessage, errorCategory, plainExplanation, "", false, 1);
    }

    public ErrorRecord(String fileName, int lineNumber, String rawMessage, String errorCategory, String plainExplanation,
                       String normalizedSignature, boolean recurring, int frequencyCount) {
        this.fileName = fileName;
        this.lineNumber = lineNumber;
        this.rawMessage = rawMessage;
        this.errorCategory = errorCategory;
        this.plainExplanation = plainExplanation;
        this.normalizedSignature = normalizedSignature != null ? normalizedSignature : "";
        this.recurring = recurring;
        this.frequencyCount = frequencyCount;
    }

    public String getFileName() {
        return fileName;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public String getRawMessage() {
        return rawMessage;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public String getPlainExplanation() {
        return plainExplanation;
    }

    public String getNormalizedSignature() {
        return normalizedSignature;
    }

    public boolean isRecurring() {
        return recurring;
    }

    public int getFrequencyCount() {
        return frequencyCount;
    }

    @Override
    public String toString() {
        return "ErrorRecord{" +
                "fileName='" + fileName + '\'' +
                ", lineNumber=" + lineNumber +
                ", rawMessage='" + rawMessage + '\'' +
                ", errorCategory='" + errorCategory + '\'' +
                ", plainExplanation='" + plainExplanation + '\'' +
                ", normalizedSignature='" + normalizedSignature + '\'' +
                ", recurring=" + recurring +
                ", frequencyCount=" + frequencyCount +
                '}';
    }
}
