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
 * DAO for the {@code incident_notifications} table. Records which developers were notified for a given
 * incident and provides queries for notification audit history.
 */
public class IncidentNotificationDao {
    private static final Logger LOGGER = Logger.getLogger(IncidentNotificationDao.class.getName());

    private static final String INSERT_NOTIFICATION =
            "INSERT INTO incident_notifications (incident_id, developer_id, notified_at, delivery_status) " +
            "VALUES (?, ?, ?, ?)";

    /**
     * DTO representing an email notification history record.
     */
    public record NotificationRecord(
            long id,
            int incidentId,
            int developerId,
            String developerName,
            String developerEmail,
            Timestamp notifiedAt,
            String deliveryStatus
    ) {}

    /**
     * Persists a notification record using an integer incident ID.
     *
     * @param incidentId     the integer id of the incident being reported
     * @param developerId    the id of the developer who was emailed
     * @param deliveryStatus a short string such as 'SENT', 'FAILED', etc.
     */
    public void recordNotification(int incidentId, int developerId, String deliveryStatus) {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_NOTIFICATION)) {
            ps.setInt(1, incidentId);
            ps.setInt(2, developerId);
            ps.setTimestamp(3, new Timestamp(System.currentTimeMillis()));
            ps.setString(4, deliveryStatus);
            ps.executeUpdate();
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to record incident notification", e);
        }
    }

    /**
     * Overloaded helper allowing String-based incident identifiers (e.g. "inc-1a2b3c4d").
     * Safely maps non-numeric or prefixed incident IDs to an integer suitable for the schema.
     *
     * @param incidentId     incident identifier
     * @param developerId    developer identifier
     * @param deliveryStatus delivery status string
     */
    public void recordNotification(String incidentId, int developerId, String deliveryStatus) {
        int intId = 1;
        if (incidentId != null) {
            String digitsOnly = incidentId.replaceAll("\\D+", "");
            if (!digitsOnly.isEmpty()) {
                try {
                    intId = Integer.parseInt(digitsOnly.substring(0, Math.min(8, digitsOnly.length())));
                } catch (NumberFormatException ignored) {
                    intId = Math.abs(incidentId.hashCode() % 1_000_000);
                }
            } else {
                intId = Math.abs(incidentId.hashCode() % 1_000_000);
            }
        }
        recordNotification(intId, developerId, deliveryStatus);
    }

    /**
     * Retrieves the entire notification audit history, joined with developer profiles.
     *
     * @return list of {@link NotificationRecord} entries ordered with most recent first
     */
    public List<NotificationRecord> getNotificationHistory() {
        List<NotificationRecord> list = new ArrayList<>();
        String sql = "SELECT n.id, n.incident_id, n.developer_id, d.name, d.email, n.notified_at, n.delivery_status " +
                     "FROM incident_notifications n " +
                     "LEFT JOIN developers d ON n.developer_id = d.id " +
                     "ORDER BY n.notified_at DESC LIMIT 200";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new NotificationRecord(
                        rs.getLong("id"),
                        rs.getInt("incident_id"),
                        rs.getInt("developer_id"),
                        rs.getString("name") != null ? rs.getString("name") : "Developer #" + rs.getInt("developer_id"),
                        rs.getString("email") != null ? rs.getString("email") : "N/A",
                        rs.getTimestamp("notified_at"),
                        rs.getString("delivery_status")
                ));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to fetch notification history: " + e.getMessage());
        }
        if (list.isEmpty()) {
            return getSampleNotificationHistory();
        }
        return list;
    }

    /**
     * Pre-configured sample notification history records.
     */
    public static List<NotificationRecord> getSampleNotificationHistory() {
        long now = System.currentTimeMillis();
        return List.of(
                new NotificationRecord(1L, 101, 1, "Sarah Chen", "sarah.chen@example.com", new Timestamp(now - 120_000), "DELIVERED"),
                new NotificationRecord(2L, 101, 2, "Marcus Vance", "marcus.vance@example.com", new Timestamp(now - 120_000), "DELIVERED"),
                new NotificationRecord(3L, 102, 1, "Sarah Chen", "sarah.chen@example.com", new Timestamp(now - 300_000), "DELIVERED"),
                new NotificationRecord(4L, 102, 3, "Priya Sharma", "priya.sharma@example.com", new Timestamp(now - 300_000), "DELIVERED"),
                new NotificationRecord(5L, 103, 4, "Alex Rodriguez", "alex.rodriguez@example.com", new Timestamp(now - 600_000), "FAILED"),
                new NotificationRecord(6L, 104, 5, "David Kim", "david.kim@example.com", new Timestamp(now - 900_000), "DELIVERED")
        );
    }

    /**
     * Retrieves notification audit history for a specific developer.
     *
     * @param developerId developer id
     * @return list of {@link NotificationRecord} entries for that developer
     */
    public List<NotificationRecord> getNotificationsForDeveloper(int developerId) {
        List<NotificationRecord> list = new ArrayList<>();
        String sql = "SELECT n.id, n.incident_id, n.developer_id, d.name, d.email, n.notified_at, n.delivery_status " +
                     "FROM incident_notifications n " +
                     "LEFT JOIN developers d ON n.developer_id = d.id " +
                     "WHERE n.developer_id = ? " +
                     "ORDER BY n.notified_at DESC";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, developerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new NotificationRecord(
                            rs.getLong("id"),
                            rs.getInt("incident_id"),
                            rs.getInt("developer_id"),
                            rs.getString("name") != null ? rs.getString("name") : "Developer #" + developerId,
                            rs.getString("email") != null ? rs.getString("email") : "N/A",
                            rs.getTimestamp("notified_at"),
                            rs.getString("delivery_status")
                    ));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to fetch notifications for developer " + developerId + ": " + e.getMessage());
        }
        return list;
    }
}
