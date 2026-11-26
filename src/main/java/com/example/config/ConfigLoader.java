package com.example.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Utility class to load configuration properties from the classpath.
 * It loads <code>config.properties</code> located in <code>src/main/resources</code>.
 */
public class ConfigLoader {
    private static final Properties PROPERTIES = new Properties();
    private static final String CONFIG_FILE = "config.properties"; // name of the file in resources

    static {
        try (InputStream in = ConfigLoader.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in != null) {
                PROPERTIES.load(in);
            } else {
                System.err.println("Config file '" + CONFIG_FILE + "' not found on classpath.");
            }
        } catch (IOException e) {
            System.err.println("Failed to load configuration: " + e.getMessage());
        }
    }

    /**
     * Retrieves a property value by key.
     */
    public static String getProperty(String key) {
        return PROPERTIES.getProperty(key);
    }

    /**
     * Retrieves a property value with a default fallback.
     */
    public static String getProperty(String key, String defaultValue) {
        return PROPERTIES.getProperty(key, defaultValue);
    }
}