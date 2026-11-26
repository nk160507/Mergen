package com.example.database;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link DeveloperRepository}.
 */
public class DeveloperRepositoryTest {

    @Test
    public void testFindEligibleRecipients() throws Exception {
        // Mock JDBC objects
        Connection mockConn = Mockito.mock(Connection.class);
        PreparedStatement mockPs = Mockito.mock(PreparedStatement.class);
        ResultSet mockRs = Mockito.mock(ResultSet.class);

        // Configure the static getConnection() to return our mock connection
        try (MockedStatic<DatabaseConfig> mocked = Mockito.mockStatic(DatabaseConfig.class)) {
            mocked.when(DatabaseConfig::getConnection).thenReturn(mockConn);

            // Prepare statement flow
            Mockito.when(mockConn.prepareStatement(Mockito.anyString())).thenReturn(mockPs);
            Mockito.when(mockPs.executeQuery()).thenReturn(mockRs);

            // Simulate two rows in the result set
            Mockito.when(mockRs.next()).thenReturn(true, true, false);
            Mockito.when(mockRs.getInt("id")).thenReturn(1, 2);
            Mockito.when(mockRs.getString("name")).thenReturn("Alice", "Bob");
            Mockito.when(mockRs.getString("email")).thenReturn("alice@example.com", "bob@example.com");
            Mockito.when(mockRs.getInt("seniority_level")).thenReturn(5, 3);
            Mockito.when(mockRs.getBoolean("is_active")).thenReturn(true, true);

            DeveloperRepository repo = new DeveloperRepository();
            List<Developer> result = repo.findEligibleRecipients(3);

            assertEquals(2, result.size());
            Developer d1 = result.get(0);
            assertEquals(1, d1.getId());
            assertEquals("Alice", d1.getName());
            assertEquals(5, d1.getSeniorityLevel());
            Developer d2 = result.get(1);
            assertEquals(2, d2.getId());
            assertEquals("Bob", d2.getName());
            assertEquals(3, d2.getSeniorityLevel());
        }
    }

    @Test
    public void testFindAllDevelopers() throws Exception {
        Connection mockConn = Mockito.mock(Connection.class);
        PreparedStatement mockPs = Mockito.mock(PreparedStatement.class);
        ResultSet mockRs = Mockito.mock(ResultSet.class);

        try (MockedStatic<DatabaseConfig> mocked = Mockito.mockStatic(DatabaseConfig.class)) {
            mocked.when(DatabaseConfig::getConnection).thenReturn(mockConn);
            Mockito.when(mockConn.prepareStatement(Mockito.contains("FROM developers"))).thenReturn(mockPs);
            Mockito.when(mockPs.executeQuery()).thenReturn(mockRs);

            Mockito.when(mockRs.next()).thenReturn(true, false);
            Mockito.when(mockRs.getInt("id")).thenReturn(1);
            Mockito.when(mockRs.getString("name")).thenReturn("Alice");
            Mockito.when(mockRs.getString("email")).thenReturn("alice@example.com");
            Mockito.when(mockRs.getInt("seniority_level")).thenReturn(5);
            Mockito.when(mockRs.getBoolean("is_active")).thenReturn(true);

            DeveloperRepository repo = new DeveloperRepository();
            List<Developer> all = repo.findAllDevelopers();

            assertNotNull(all);
            assertEquals(1, all.size());
            assertTrue(all.get(0).isActive());
        }
    }
}
