package com.example.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class IncidentNotificationDaoTest {

    @Test
    @DisplayName("recordNotification with string incident ID safely inserts into database")
    public void testRecordNotificationWithStringId() throws Exception {
        Connection mockConn = mock(Connection.class);
        PreparedStatement mockPs = mock(PreparedStatement.class);

        try (MockedStatic<DatabaseConfig> dbMock = Mockito.mockStatic(DatabaseConfig.class)) {
            dbMock.when(DatabaseConfig::getConnection).thenReturn(mockConn);
            when(mockConn.prepareStatement(anyString())).thenReturn(mockPs);

            IncidentNotificationDao dao = new IncidentNotificationDao();
            dao.recordNotification("inc-88412", 5, "SENT");

            verify(mockPs, times(1)).setInt(eq(1), eq(88412));
            verify(mockPs, times(1)).setInt(eq(2), eq(5));
            verify(mockPs, times(1)).setString(eq(4), eq("SENT"));
            verify(mockPs, times(1)).executeUpdate();
        }
    }

    @Test
    @DisplayName("getNotificationHistory queries database and maps rows into records")
    public void testGetNotificationHistory() throws Exception {
        Connection mockConn = mock(Connection.class);
        PreparedStatement mockPs = mock(PreparedStatement.class);
        ResultSet mockRs = mock(ResultSet.class);

        try (MockedStatic<DatabaseConfig> dbMock = Mockito.mockStatic(DatabaseConfig.class)) {
            dbMock.when(DatabaseConfig::getConnection).thenReturn(mockConn);
            when(mockConn.prepareStatement(anyString())).thenReturn(mockPs);
            when(mockPs.executeQuery()).thenReturn(mockRs);

            when(mockRs.next()).thenReturn(true, false);
            when(mockRs.getLong("id")).thenReturn(10L);
            when(mockRs.getInt("incident_id")).thenReturn(999);
            when(mockRs.getInt("developer_id")).thenReturn(3);
            when(mockRs.getString("name")).thenReturn("Alice");
            when(mockRs.getString("email")).thenReturn("alice@example.com");
            when(mockRs.getTimestamp("notified_at")).thenReturn(new Timestamp(System.currentTimeMillis()));
            when(mockRs.getString("delivery_status")).thenReturn("SENT");

            IncidentNotificationDao dao = new IncidentNotificationDao();
            List<IncidentNotificationDao.NotificationRecord> history = dao.getNotificationHistory();

            assertNotNull(history);
            assertEquals(1, history.size());
            assertEquals("Alice", history.get(0).developerName());
            assertEquals("SENT", history.get(0).deliveryStatus());
        }
    }
}
