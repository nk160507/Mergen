package com.example.database;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import java.lang.reflect.Field;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link DatabaseConfig}.
 */
public class DatabaseConfigTest {

    @Test
    public void testJdbcUrlConstant() throws Exception {
        // Use reflection to access the private static URL field.
        Field urlField = DatabaseConfig.class.getDeclaredField("URL");
        urlField.setAccessible(true);
        String url = (String) urlField.get(null);
        assertEquals("jdbc:mysql://localhost:3306/incident_db?useSSL=false&allowPublicKeyRetrieval=true", url);
    }
}
