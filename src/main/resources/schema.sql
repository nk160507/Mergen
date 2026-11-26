-- Database schema for Incident Triage System
-- ------------------------------------------------------------
-- Table: developers
CREATE TABLE IF NOT EXISTS developers (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(255) NOT NULL,
    seniority_level INT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- Table: error_history
-- Stores normalized error signatures to track frequency of recurring errors.
CREATE TABLE IF NOT EXISTS error_history (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    error_log TEXT NOT NULL,
    logged_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    application_name VARCHAR(200) NOT NULL,
    normalized_signature VARCHAR(500) NOT NULL,
    frequency_count INT NOT NULL DEFAULT 1,
    UNIQUE KEY uq_norm_sig (normalized_signature)
);

-- Table: incident_notifications
-- Records which developers were emailed for a given incident.
CREATE TABLE IF NOT EXISTS incident_notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    incident_id INT NOT NULL,
    developer_id INT NOT NULL,
    notified_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    delivery_status VARCHAR(50) NOT NULL,
    FOREIGN KEY (developer_id) REFERENCES developers(id) ON DELETE CASCADE
);

-- ------------------------------------------------------------
-- Sample entries for developers with dummy emails
-- ------------------------------------------------------------
INSERT INTO developers (id, name, email, seniority_level, is_active) VALUES
(1, 'Sarah Chen', 'sarah.chen@example.com', 5, TRUE),
(2, 'Marcus Vance', 'marcus.vance@example.com', 4, TRUE),
(3, 'Priya Sharma', 'priya.sharma@example.com', 4, TRUE),
(4, 'Alex Rodriguez', 'alex.rodriguez@example.com', 3, TRUE),
(5, 'David Kim', 'david.kim@example.com', 3, TRUE),
(6, 'Emily Watson', 'emily.watson@example.com', 3, TRUE),
(7, 'Jordan Lee', 'jordan.lee@example.com', 2, TRUE),
(8, 'Aisha Patel', 'aisha.patel@example.com', 2, TRUE),
(9, 'Elena Rostova', 'elena.rostova@example.com', 2, FALSE),
(10, 'Liam O''Connor', 'liam.oconnor@example.com', 1, FALSE)
ON DUPLICATE KEY UPDATE name=VALUES(name), email=VALUES(email), seniority_level=VALUES(seniority_level), is_active=VALUES(is_active);

-- ------------------------------------------------------------
-- Sample entries for recurring error history
-- ------------------------------------------------------------
INSERT INTO error_history (id, error_log, application_name, normalized_signature, frequency_count) VALUES
(1, 'Main.java:15: error: incompatible types: String cannot be converted to int', 'CompilerErrorTranslator', 'Main.java error incompatible types String cannot be converted to int', 6),
(2, 'AuthFilter.java:42: error: cannot find symbol: class TokenDecoder', 'AuthFilter', 'AuthFilter.java error cannot find symbol class TokenDecoder', 3),
(3, 'java.lang.NullPointerException: Token verification failed at line 42', 'AuthFilterService', 'java.lang.NullPointerException: Token verification failed', 7),
(4, 'HikariPool-1: Connection pool exhausted. Lock wait timeout in DB.', 'CoreEngine', 'HikariPool Connection pool exhausted. Lock wait timeout in DB.', 5),
(5, 'OrderController.java:88: error: expected ;', 'OrderService', 'OrderController.java error expected', 2),
(6, 'PaymentGateway.java:104: error: package com.stripe.model does not exist', 'PaymentService', 'PaymentGateway.java error package com.stripe.model does not exist', 4),
(7, 'java.sql.SQLException: Access denied for user root@localhost', 'DatabaseConfig', 'java.sql.SQLException: Access denied for user root@localhost', 2)
ON DUPLICATE KEY UPDATE frequency_count=VALUES(frequency_count);

-- ------------------------------------------------------------
-- Sample entries for incident notifications
-- ------------------------------------------------------------
INSERT INTO incident_notifications (id, incident_id, developer_id, delivery_status) VALUES
(1, 101, 1, 'DELIVERED'),
(2, 101, 2, 'DELIVERED'),
(3, 102, 1, 'DELIVERED'),
(4, 102, 3, 'DELIVERED'),
(5, 103, 4, 'FAILED'),
(6, 104, 5, 'DELIVERED'),
(7, 105, 6, 'DELIVERED'),
(8, 105, 7, 'DELIVERED'),
(9, 106, 8, 'SENT'),
(10, 107, 1, 'DELIVERED'),
(11, 107, 2, 'DELIVERED')
ON DUPLICATE KEY UPDATE delivery_status=VALUES(delivery_status);
