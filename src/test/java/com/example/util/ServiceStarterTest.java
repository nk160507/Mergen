package com.example.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.*;

public class ServiceStarterTest {

    @Test
    @DisplayName("isPortOpen correctly detects open and closed sockets")
    public void testIsPortOpen() throws IOException {
        // Find an open port by binding a ServerSocket
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
            assertTrue(ServiceStarter.isPortOpen(port), "Port should be detected as open");
        }
        // Once the server socket is closed, isPortOpen should return false
        assertFalse(ServiceStarter.isPortOpen(port), "Port should be detected as closed after socket closed");
    }

    @Test
    @DisplayName("Result object correctly reflects service health and errors")
    public void testResultHealthLogic() {
        ServiceStarter.Result okResult = new ServiceStarter.Result(true);
        assertTrue(okResult.allOk());
        assertTrue(okResult.errors.isEmpty());
        assertTrue(okResult.toString().contains("mysql=true"));

        ServiceStarter.Result failingResult = new ServiceStarter.Result(false);
        failingResult.errors.add("MySQL service not started.");
        assertFalse(failingResult.allOk());
        assertEquals(1, failingResult.errors.size());
        assertTrue(failingResult.toString().contains("MySQL service not started."));
    }

    @Test
    @DisplayName("ensureServices returns a valid Result instance without unhandled exceptions")
    public void testEnsureServicesReturnsResult() {
        ServiceStarter.Result result = ServiceStarter.ensureServices();
        assertNotNull(result, "ensureServices should return a non-null Result");
        assertNotNull(result.errors, "Errors list should not be null");
    }
}
