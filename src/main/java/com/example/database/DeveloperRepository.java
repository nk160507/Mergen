package com.example.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Repository for accessing and managing {@link Developer} records in the MySQL database.
 */
public class DeveloperRepository {
    private static final Logger LOGGER = Logger.getLogger(DeveloperRepository.class.getName());

    private static final String SELECT_ELIGIBLE =
            "SELECT id, name, email, seniority_level, is_active " +
            "FROM developers " +
            "WHERE is_active = TRUE AND seniority_level >= ? " +
            "ORDER BY seniority_level DESC, name ASC";

    private static final String SELECT_ALL =
            "SELECT id, name, email, seniority_level, is_active " +
            "FROM developers " +
            "ORDER BY seniority_level DESC, name ASC";

    /**
     * Finds all active developers whose seniority level meets or exceeds the given incident level.
     *
     * @param incidentLevel the severity/incidence level (1‑5)
     * @return list of matching {@link Developer} objects; may be empty but never {@code null}
     */
    public List<Developer> findEligibleRecipients(int incidentLevel) {
        List<Developer> result = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ELIGIBLE)) {
            ps.setInt(1, incidentLevel);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Developer dev = new Developer(
                            rs.getInt("id"),
                            rs.getString("name"),
                            rs.getString("email"),
                            rs.getInt("seniority_level"),
                            rs.getBoolean("is_active")
                    );
                    result.add(dev);
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error querying eligible developers: " + e.getMessage());
        }

        if (result.isEmpty()) {
            return getSampleDevelopers().stream()
                    .filter(d -> d.isActive() && d.getSeniorityLevel() >= incidentLevel)
                    .toList();
        }
        return result;
    }

    /**
     * Retrieves all developers in the database, ordered by seniority and name.
     *
     * @return list of all developers
     */
    public List<Developer> findAllDevelopers() {
        List<Developer> result = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Developer dev = new Developer(
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getInt("seniority_level"),
                        rs.getBoolean("is_active")
                );
                result.add(dev);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error querying all developers: " + e.getMessage());
        }

        // If table is completely empty, attempt to seed in DB or return sample developers
        if (result.isEmpty()) {
            seedDefaultsIfEmpty();
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new Developer(
                            rs.getInt("id"),
                            rs.getString("name"),
                            rs.getString("email"),
                            rs.getInt("seniority_level"),
                            rs.getBoolean("is_active")
                    ));
                }
            } catch (SQLException ignored) {}
        }

        if (result.isEmpty()) {
            return getSampleDevelopers();
        }
        return result;
    }

    /**
     * Returns pre-configured sample developer records with dummy email addresses.
     */
    public static List<Developer> getSampleDevelopers() {
        return List.of(
                new Developer(1, "Sarah Chen", "sarah.chen@example.com", 5, true),
                new Developer(2, "Marcus Vance", "marcus.vance@example.com", 4, true),
                new Developer(3, "Priya Sharma", "priya.sharma@example.com", 4, true),
                new Developer(4, "Alex Rodriguez", "alex.rodriguez@example.com", 3, true),
                new Developer(5, "David Kim", "david.kim@example.com", 3, true),
                new Developer(6, "Emily Watson", "emily.watson@example.com", 3, true),
                new Developer(7, "Jordan Lee", "jordan.lee@example.com", 2, true),
                new Developer(8, "Aisha Patel", "aisha.patel@example.com", 2, true),
                new Developer(9, "Elena Rostova", "elena.rostova@example.com", 2, false),
                new Developer(10, "Liam O'Connor", "liam.oconnor@example.com", 1, false)
        );
    }

    /**
     * Seeds initial on-call developer records if the table is currently empty.
     */
    public void seedDefaultsIfEmpty() {
        try (Connection conn = DatabaseConfig.getConnection()) {
            try (PreparedStatement psCount = conn.prepareStatement("SELECT COUNT(*) FROM developers");
                 ResultSet rs = psCount.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 0) {
                    String insertSql = "INSERT INTO developers (name, email, seniority_level, is_active) VALUES (?, ?, ?, ?)";
                    try (PreparedStatement psInsert = conn.prepareStatement(insertSql)) {
                        for (Developer dev : getSampleDevelopers()) {
                            psInsert.setString(1, dev.getName());
                            psInsert.setString(2, dev.getEmail());
                            psInsert.setInt(3, dev.getSeniorityLevel());
                            psInsert.setBoolean(4, dev.isActive());
                            psInsert.executeUpdate();
                        }
                    }
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.FINE, "Could not seed developers: " + e.getMessage());
        }
    }
}
