# Mergen (Compiler Error Translator & Automated Incident Triage System)

Mergen is an automated incident triage and developer productivity platform. It monitors compilation builds, scans application logs, extracts and normalizes stack traces into recurring signatures, leverages Google Gemini AI (with heuristic synthesis fallback) to triage severity and determine root causes, and routes incident alerts to on-call engineers via an embedded web server and email notifications.

## Key Features

- **Compiler Error Translation:** Parses raw `javac` compilation diagnostics and stack traces into structured records with plain-English root-cause explanations.
- **External Log Directory Watcher:** Scans distributed application log directories, strips line numbers/timestamps to compute normalized error signatures.
- **MySQL Recurrence Tracking:** Integrates with MySQL via HikariCP connection pooling to track error frequency across incidents (`error_history`, `developers`, `incident_notifications`).
- **Google Gemini Diagnostic Inference:** Asynchronous single-LLM diagnostic triage powered by SwingWorker to keep the Swing UI responsive.
- **On-Call Engineering Dispatch:** Queries eligible active developers by seniority threshold and logs email dispatch audit records.

## Project Structure

```
Mergen/
├── pom.xml                                    # Root Maven POM
├── src/
│   ├── main/
│   │   ├── java/com/example/
│   │   │   ├── Main.java                      # GUI Application entrypoint
│   │   │   ├── build/                         # Build process runner
│   │   │   ├── config/                        # Configuration loader
│   │   │   ├── database/                      # MySQL DAOs (HikariCP, DeveloperRepo, ErrorHistoryDao)
│   │   │   ├── diagnostics/                   # IncidentOrchestrator & Gemini classifier
│   │   │   ├── parser/                        # ErrorParser & LogParser
│   │   │   ├── ui/                            # DesktopDashboard (Swing GUI)
│   │   │   └── util/                          # Embedded WebServer & Email service
│   │   └── resources/
│   │       ├── config.properties.example      # Configuration template
│   │       ├── email.properties.example       # Email settings template
│   │       └── schema.sql                     # Database schema & sample seed data
│   └── test/                                  # Full JUnit 5 & Mockito test suite
```

## Quick Start

1. **Database Setup:**
   - Ensure MySQL 8.0 is running on port 3306.
   - Execute `src/main/resources/schema.sql` to initialize `incident_db` and seed sample records.

2. **Configuration:**
   - Copy `src/main/resources/config.properties.example` to `src/main/resources/config.properties`.
   - Update `db.password` with your MySQL password and optionally add your `gemini.api.key`.

3. **Build & Run:**
   ```bash
   mvn clean compile
   mvn exec:java -Pgui
   ```

4. **Run Unit Tests:**
   ```bash
   mvn test
   ```
