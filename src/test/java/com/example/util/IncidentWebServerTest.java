package com.example.util;

import static org.junit.jupiter.api.Assertions.*;

import com.example.diagnostics.IncidentReport;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link IncidentWebServer} and the {@link IncidentRouteHandler}.
 */
public class IncidentWebServerTest {
    private static IncidentWebServer server;
    private static int port;
    private static final HttpClient client = HttpClient.newHttpClient();

    @BeforeAll
    public static void setUp() throws IOException {
        // Use port 0 to let the OS pick a free port.
        System.setProperty("incident.web.port", "0");
        server = IncidentWebServer.create();
        server.start();
        port = server.getPort();
    }

    @AfterAll
    public static void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    public void testDemoIncidentPage() throws Exception {
        URI uri = new URI("http://localhost:" + port + "/incident?id=demo");
        HttpRequest request = HttpRequest.newBuilder(uri).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), "Expected HTTP 200 OK");
        String body = response.body();
        assertTrue(body.contains("Demo Incident"), "Response should contain incident title");
        assertTrue(body.contains("Database"), "Response should list the Database component");
        assertTrue(body.contains("Cache"), "Response should list the Cache component");
    }

    @Test
    public void testMissingIdParameter() throws Exception {
        URI uri = new URI("http://localhost:" + port + "/incident");
        HttpRequest request = HttpRequest.newBuilder(uri).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(400, response.statusCode(), "Expected HTTP 400 Bad Request when id is missing");
    }

    @Test
    public void testUnknownIncident() throws Exception {
        URI uri = new URI("http://localhost:" + port + "/incident?id=unknown");
        HttpRequest request = HttpRequest.newBuilder(uri).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(404, response.statusCode(), "Expected HTTP 404 Not Found for unknown incident id");
    }
}
