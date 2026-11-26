package com.example.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ErrorHistoryDaoTest {

    @Test
    @DisplayName("checkAndRecordError detects recurring error and increments count")
    public void testRecurringErrorDetectedAndIncremented() throws Exception {
        Connection mockConn = mock(Connection.class);
        PreparedStatement mockSelectPs = mock(PreparedStatement.class);
        PreparedStatement mockUpdatePs = mock(PreparedStatement.class);
        ResultSet mockRs = mock(ResultSet.class);

        try (MockedStatic<DatabaseConfig> dbConfigMock = Mockito.mockStatic(DatabaseConfig.class)) {
            dbConfigMock.when(DatabaseConfig::getConnection).thenReturn(mockConn);

            when(mockConn.prepareStatement(contains("SELECT id, frequency_count"))).thenReturn(mockSelectPs);
            when(mockConn.prepareStatement(contains("UPDATE error_history SET frequency_count"))).thenReturn(mockUpdatePs);
            when(mockSelectPs.executeQuery()).thenReturn(mockRs);

            // Simulate existing record with frequency_count = 3
            when(mockRs.next()).thenReturn(true);
            when(mockRs.getLong("id")).thenReturn(42L);
            when(mockRs.getInt("frequency_count")).thenReturn(3);

            ErrorHistoryDao dao = new ErrorHistoryDao();
            ErrorHistoryDao.ErrorSignatureStatus status = dao.checkAndRecordError(
                    "NullPointerException in Auth",
                    "AuthApp",
                    "java.lang.NullPointerException at com.example.Auth"
            );

            assertTrue(status.isRecurring(), "Should be flagged as recurring error");
            assertEquals(4, status.getOccurrenceCount(), "Occurrence count should increment from 3 to 4");
            assertEquals(42L, status.getId());

            // Verify update was executed with id 42
            verify(mockUpdatePs, times(1)).setLong(eq(2), eq(42L));
            verify(mockUpdatePs, times(1)).executeUpdate();
        }
    }

    @Test
    @DisplayName("checkAndRecordError records first occurrence when signature is not found")
    public void testFirstOccurrenceInserted() throws Exception {
        Connection mockConn = mock(Connection.class);
        PreparedStatement mockSelectPs = mock(PreparedStatement.class);
        PreparedStatement mockInsertPs = mock(PreparedStatement.class);
        ResultSet mockSelectRs = mock(ResultSet.class);
        ResultSet mockGeneratedKeys = mock(ResultSet.class);

        try (MockedStatic<DatabaseConfig> dbConfigMock = Mockito.mockStatic(DatabaseConfig.class)) {
            dbConfigMock.when(DatabaseConfig::getConnection).thenReturn(mockConn);

            when(mockConn.prepareStatement(contains("SELECT id, frequency_count"))).thenReturn(mockSelectPs);
            when(mockConn.prepareStatement(contains("INSERT INTO error_history"), anyInt())).thenReturn(mockInsertPs);
            when(mockSelectPs.executeQuery()).thenReturn(mockSelectRs);

            // Simulate not found
            when(mockSelectRs.next()).thenReturn(false);

            when(mockInsertPs.getGeneratedKeys()).thenReturn(mockGeneratedKeys);
            when(mockGeneratedKeys.next()).thenReturn(true);
            when(mockGeneratedKeys.getLong(1)).thenReturn(101L);

            ErrorHistoryDao dao = new ErrorHistoryDao();
            ErrorHistoryDao.ErrorSignatureStatus status = dao.checkAndRecordError(
                    "New Error Log",
                    "PaymentApp",
                    "java.lang.IllegalArgumentException: Invalid amount"
            );

            assertFalse(status.isRecurring(), "First occurrence should not be flagged as recurring");
            assertEquals(1, status.getOccurrenceCount());
            assertEquals(101L, status.getId());

            verify(mockInsertPs, times(1)).executeUpdate();
        }
    }
}
