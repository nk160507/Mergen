package com.example.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * DAO for the {@code error_history} table. Provides methods to insert error logs,
 * check normalized error signatures for recurrence, and track frequency counts.
 */
public class ErrorHistoryDao {
    private static final Logger LOGGER = Logger.getLogger(ErrorHistoryDao.class.getName());

    private static final String INSERT_ERROR =
            "INSERT INTO error_history (error_log, logged_at, application_name, normalized_signature, frequency_count) " +
            "VALUES (?, ?, ?, ?, 1)";

    private static final String SELECT_BY_SIGNATURE =
            "SELECT id, frequency_count FROM error_history WHERE normalized_signature = ?";

    private static final String UPDATE_FREQUENCY =
            "UPDATE error_history SET frequency_count = frequency_count + 1, logged_at = ? WHERE id = ?";

    /**
     * Value object representing the status of an error signature in the database.
     */
    public static class ErrorSignatureStatus {
        private final boolean recurring;
        private final int occurrenceCount;
        private final long id;
        private final String normalizedSignature;

        public ErrorSignatureStatus(boolean recurring, int occurrenceCount, long id, String normalizedSignature) {
            this.recurring = recurring;
            this.occurrenceCount = occurrenceCount;
            this.id = id;
            this.normalizedSignature = normalizedSignature;
        }

        public boolean isRecurring() {
            return recurring;
        }

        public int getOccurrenceCount() {
            return occurrenceCount;
        }

        public long getId() {
            return id;
        }

        public String getNormalizedSignature() {
            return normalizedSignature;
        }

        @Override
        public String toString() {
            return "ErrorSignatureStatus{" +
                    "recurring=" + recurring +
                    ", occurrenceCount=" + occurrenceCount +
                    ", id=" + id +
                    ", normalizedSignature='" + normalizedSignature + '\'' +
                    '}';
        }
    }

    /**
     * Checks if the normalized error signature exists in the {@code error_history} table.
     * If it exists: flags as recurring, increments {@code frequency_count}, and updates {@code logged_at}.
     * If it does not exist: inserts a new record with {@code frequency_count = 1}.
     *
     * @param errorLog            the raw error log or stack trace
     * @param applicationName     the target application name
     * @param normalizedSignature the normalized signature without timestamps or line numbers
     * @return {@link ErrorSignatureStatus} containing recurrence status and occurrence count
     */
    public ErrorSignatureStatus checkAndRecordError(String errorLog, String applicationName, String normalizedSignature) {
        if (normalizedSignature == null || normalizedSignature.isBlank()) {
            return new ErrorSignatureStatus(false, 1, -1, "");
        }

        // Clamp signature length to fit safely in database VARCHAR(500)
        String sig = normalizedSignature.length() > 500 ? normalizedSignature.substring(0, 500) : normalizedSignature;
        String app = (applicationName != null && !applicationName.isBlank()) ? applicationName : "ExternalApp";
        String log = (errorLog != null) ? errorLog : sig;

        try (Connection conn = DatabaseConfig.getConnection()) {
            // 1. Check if signature already exists
            try (PreparedStatement psSelect = conn.prepareStatement(SELECT_BY_SIGNATURE)) {
                psSelect.setString(1, sig);
                try (ResultSet rs = psSelect.executeQuery()) {
                    if (rs.next()) {
                        long id = rs.getLong("id");
                        int currentCount = rs.getInt("frequency_count");
                        int newCount = currentCount + 1;

                        // Increment occurrence count and update timestamp
                        try (PreparedStatement psUpdate = conn.prepareStatement(UPDATE_FREQUENCY)) {
                            psUpdate.setTimestamp(1, new Timestamp(System.currentTimeMillis()));
                            psUpdate.setLong(2, id);
                            psUpdate.executeUpdate();
                        }
                        return new ErrorSignatureStatus(true, newCount, id, sig);
                    }
                }
            }

            // 2. New signature: insert fresh row
            try (PreparedStatement psInsert = conn.prepareStatement(INSERT_ERROR, PreparedStatement.RETURN_GENERATED_KEYS)) {
                psInsert.setString(1, log);
                psInsert.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
                psInsert.setString(3, app);
                psInsert.setString(4, sig);
                psInsert.executeUpdate();

                long generatedId = -1;
                try (ResultSet keys = psInsert.getGeneratedKeys()) {
                    if (keys.next()) {
                        generatedId = keys.getLong(1);
                    }
                }
                return new ErrorSignatureStatus(false, 1, generatedId, sig);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to check and record error history for signature: " + sig, e);
            return new ErrorSignatureStatus(false, 1, -1, sig);
        }
    }

    /**
     * Checks whether an error signature exists in the database without modifying its occurrence count.
     *
     * @param normalizedSignature the normalized signature
     * @return {@link ErrorSignatureStatus} reflecting existing record or not found
     */
    public ErrorSignatureStatus checkSignature(String normalizedSignature) {
        if (normalizedSignature == null || normalizedSignature.isBlank()) {
            return new ErrorSignatureStatus(false, 0, -1, "");
        }
        String sig = normalizedSignature.length() > 500 ? normalizedSignature.substring(0, 500) : normalizedSignature;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_SIGNATURE)) {
            ps.setString(1, sig);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long id = rs.getLong("id");
                    int count = rs.getInt("frequency_count");
                    return new ErrorSignatureStatus(true, count, id, sig);
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to query error signature: " + sig, e);
        }
        return new ErrorSignatureStatus(false, 0, -1, sig);
    }

    /**
     * Persists or increments an error signature in {@code error_history}.
     *
     * @param errorLog            the raw error log text
     * @param applicationName     the name of the target application
     * @param normalizedSignature the error signature stripped of line numbers/timestamps
     */
    public void recordError(String errorLog, String applicationName, String normalizedSignature) {
        checkAndRecordError(errorLog, applicationName, normalizedSignature);
    }

    /**
     * Retrieves all error signatures with a frequency count greater than or equal to the supplied threshold.
     *
     * @param minCount minimum occurrences to be considered recurring
     * @return list of {@link ErrorRecord} objects
     */
    public List<ErrorRecord> getRecurringErrors(int minCount) {
        List<ErrorRecord> records = new ArrayList<>();
        String sql = "SELECT id, error_log, logged_at, application_name, normalized_signature, frequency_count " +
                     "FROM error_history WHERE frequency_count >= ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, minCount);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ErrorRecord rec = new ErrorRecord(
                            rs.getLong("id"),
                            rs.getString("error_log"),
                            rs.getTimestamp("logged_at"),
                            rs.getString("application_name"),
                            rs.getString("normalized_signature"),
                            rs.getInt("frequency_count"));
                    records.add(rec);
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to fetch recurring errors", e);
        }
        return records;
    }
}

/**
 * Simple DTO representing a row from {@code error_history}.
 */
class ErrorRecord {
    private final long id;
    private final String errorLog;
    private final Timestamp loggedAt;
    private final String applicationName;
    private final String normalizedSignature;
    private final int frequencyCount;

    public ErrorRecord(long id, String errorLog, Timestamp loggedAt, String applicationName,
                       String normalizedSignature, int frequencyCount) {
        this.id = id;
        this.errorLog = errorLog;
        this.loggedAt = loggedAt;
        this.applicationName = applicationName;
        this.normalizedSignature = normalizedSignature;
        this.frequencyCount = frequencyCount;
    }

    public long getId() { return id; }
    public String getErrorLog() { return errorLog; }
    public Timestamp getLoggedAt() { return loggedAt; }
    public String getApplicationName() { return applicationName; }
    public String getNormalizedSignature() { return normalizedSignature; }
    public int getFrequencyCount() { return frequencyCount; }
}
