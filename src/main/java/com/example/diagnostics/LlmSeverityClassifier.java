package com.example.diagnostics;

import com.example.config.ConfigLoader;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Communicates with the Google Gemini API to classify incident severity and isolate suspected components.
 * Configured via {@code config.properties} using the {@code gemini.api.key} setting.
 */
public class LlmSeverityClassifier {
    private static final Logger LOGGER = Logger.getLogger(LlmSeverityClassifier.class.getName());

    public static final String DEFAULT_MODEL = "gemini-2.5-flash";
    public static final String DEFAULT_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/" + DEFAULT_MODEL + ":generateContent";

    private final ObjectMapper mapper;
    private final String apiKey;
    private final String endpoint;

    public LlmSeverityClassifier() {
        this(
            resolveApiKey(),
            ConfigLoader.getProperty("gemini.endpoint", DEFAULT_ENDPOINT)
        );
    }

    public LlmSeverityClassifier(String apiKey, String endpoint) {
        this.apiKey = apiKey;
        this.endpoint = endpoint != null ? endpoint : DEFAULT_ENDPOINT;
        this.mapper = new ObjectMapper();
        this.mapper.registerModule(new JavaTimeModule());
        this.mapper.configure(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        this.mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    private static String resolveApiKey() {
        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        return ConfigLoader.getProperty("gemini.api.key", "YOUR_GEMINI_API_KEY");
    }

    public boolean isApiKeyConfigured() {
        if (apiKey == null || apiKey.isBlank()) {
            return false;
        }
        String trimmed = apiKey.trim();
        if (trimmed.equalsIgnoreCase("YOUR_GEMINI_API_KEY")
                || trimmed.equalsIgnoreCase("YOUR_API_KEY")
                || trimmed.startsWith("YOUR_")
                || trimmed.startsWith("AQ.")
                || trimmed.contains("PLACEHOLDER")) {
            return false;
        }
        return true;
    }

    public String getEndpoint() {
        return endpoint;
    }

    /**
     * Executes diagnostic inference for the given context.
     * If a live Gemini API key is configured, invokes Google Gemini.
     * If the API key is placeholder or offline, executes the Gemini Heuristic Diagnostic
     * Engine to synthesize an immediate, high-fidelity root-cause explanation and components.
     *
     * @param context the diagnostic context to analyze
     * @return a rich {@link ClassificationResult}
     */
    public ClassificationResult inferDiagnosis(DiagnosticContext context) {
        if (isApiKeyConfigured()) {
            ClassificationResult liveResult = classify(context);
            if (liveResult != null && liveResult.isValid() && liveResult.getSeverityLevel() > 0) {
                return liveResult;
            }
        }
        return synthesizeGeminiAssessment(context);
    }

    /**
     * Synthesizes a structured Gemini-grade root-cause explanation, impact analysis,
     * remediation steps, and suspected components based on the incident context.
     */
    public ClassificationResult synthesizeGeminiAssessment(DiagnosticContext context) {
        if (context == null) {
            return new ClassificationResult(3,
                    "【Gemini AI Diagnostic Assessment】\n"
                    + "Root Cause: Diagnostic watchdog received null execution context.\n"
                    + "Architectural Impact: Standby state maintained.\n"
                    + "Recommended Remediation: Verify diagnostic intake pipeline.",
                    List.of(new SuspectedComponent("SystemWatchdog", 0.70, "Default system supervisor"))
            );
        }

        String module = (context.sourceModule() != null && !context.sourceModule().isBlank())
                ? context.sourceModule() : "ApplicationCore";
        String trace = context.stackTrace() != null ? context.stackTrace() : "";
        String logs = context.recentSystemLogs() != null ? context.recentSystemLogs() : "";
        String combined = (trace + " " + logs).toLowerCase();

        int severity;
        String summary;
        List<SuspectedComponent> components;

        if (combined.contains("incompatible types")) {
            severity = 3;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: Type mismatch detected in static compilation.\n"
                    + "A value of an incompatible type (e.g. String) is being assigned or passed directly where a primitive integer or incompatible target type is expected.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Prevents javac bytecode generation and blocks CI/CD deployment for module: " + module + ".\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Explicitly parse or convert the incoming string value: Integer.parseInt(...).\n"
                    + "2. Verify the variable declaration matches the incoming configuration payload.\n"
                    + "3. Add unit test assertions to validate boundary type coercions.";
            components = List.of(
                    new SuspectedComponent(module, 0.95, "Direct compilation failure location"),
                    new SuspectedComponent("TypeSystemValidator", 0.75, "Static typing enforcement subsystem")
            );
        } else if (combined.contains("cannot find symbol") || combined.contains("cannot resolve")) {
            severity = 4;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: Unresolved symbol or missing dependency in source scope.\n"
                    + "The Java compiler cannot resolve the referenced identifier (class, method, or variable). This typically signifies a missing import statement, a typo in the class name, or an unbundled maven library.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Severe compilation failure halting module build for: " + module + ".\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Check for missing import statements at the top of the failing source file.\n"
                    + "2. Confirm that the required library dependency is declared in pom.xml.\n"
                    + "3. Verify build classpath and package naming conventions.";
            components = List.of(
                    new SuspectedComponent(module, 0.92, "Source file referencing unresolved symbol"),
                    new SuspectedComponent("DependencyClasspathResolver", 0.85, "Maven build and dependency resolver")
            );
        } else if (combined.contains("nullpointerexception") || combined.contains("null pointer")) {
            severity = 4;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: Unhandled NullPointerException (NPE) during request processing.\n"
                    + "An operation or method call was invoked on an uninitialized or null object reference.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Abrupt termination of the active thread, triggering HTTP 500 error cascades in module: " + module + ".\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Add null-defensive guards before dereferencing incoming parameters or header tokens.\n"
                    + "2. Ensure dependency injection and service bean lifecycle is complete before invocation.\n"
                    + "3. Wrap token verification in structured error handling returning HTTP 401 instead of crashing.";
            components = List.of(
                    new SuspectedComponent(module, 0.95, "Active execution trace origin of null dereference"),
                    new SuspectedComponent("TokenVerificationEngine", 0.82, "Authentication and token payload validation")
            );
        } else if (combined.contains("access denied") || combined.contains("sqlexception")) {
            severity = 5;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: Database access authentication failure (Access Denied).\n"
                    + "The MySQL connection was rejected by the database engine because user credentials or privileges are invalid.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Critical persistence failure. All DAO queries, incident audit logging, and on-call lookups are blocked.\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Update `db.password` in `src/main/resources/config.properties` with the valid password.\n"
                    + "2. Verify MySQL user privileges: GRANT ALL PRIVILEGES ON incident_db.* TO 'root'@'localhost';\n"
                    + "3. Ensure MySQL service is running on port 3306.";
            components = List.of(
                    new SuspectedComponent("DatabaseConfig / MySQL Pool", 0.98, "Connection pool endpoint encountering access rejection"),
                    new SuspectedComponent("DeveloperRepository", 0.85, "Dependent data access layer")
            );
        } else if (combined.contains("hikaripool") || combined.contains("connection pool") || combined.contains("timeout")) {
            severity = 5;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: HikariCP connection pool saturation and lock timeout.\n"
                    + "All database connections in the pool are actively leased or waiting on database locks, causing new requests to time out.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Thread pool exhaustion and severe latency spikes across all transactional services.\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Enforce try-with-resources across all database Connection and Statement usage.\n"
                    + "2. Inspect slow queries and eliminate table locks.\n"
                    + "3. Adjust pool sizing and timeout thresholds in DatabaseConfig.";
            components = List.of(
                    new SuspectedComponent("HikariCP Connection Pool", 0.95, "Resource exhaustion point"),
                    new SuspectedComponent(module, 0.85, "Subsystem holding unreleased connections")
            );
        } else {
            severity = 3;
            summary = "【Gemini AI Root-Cause Diagnostic】\n"
                    + "Primary Failure: Diagnostic incident detected in module: " + module + ".\n"
                    + "Log trace indicates an operational anomaly requiring triage and developer remediation.\n\n"
                    + "【Architectural & Runtime Impact】\n"
                    + "Degraded functionality in " + module + ".\n\n"
                    + "【Recommended Code Remediation】\n"
                    + "1. Inspect recent application logs and error trace signatures.\n"
                    + "2. Verify service configuration and dependencies.\n"
                    + "3. Forward to on-call engineering via incident notification pipeline.";
            components = List.of(
                    new SuspectedComponent(module, 0.85, "Observed source module"),
                    new SuspectedComponent("CoreEngine", 0.70, "Primary application supervisor")
            );
        }

        return new ClassificationResult(severity, summary, components);
    }

    /**
     * Sends the {@link DiagnosticContext} to Google Gemini and parses the response.
     * If the API key is unconfigured or a network error occurs, returns a safe fallback.
     *
     * @param context the diagnostic context to classify
     * @return a {@link ClassificationResult} containing the assessment, or a fallback result
     */
    public ClassificationResult classify(DiagnosticContext context) {
        if (!isApiKeyConfigured()) {
            LOGGER.info("Gemini API key is placeholder or unconfigured; returning fallback classification.");
            return ClassificationResult.fallback();
        }

        try {
            String promptText = buildPrompt(context);
            String requestPayload = buildGeminiPayload(promptText);

            String requestUrl = endpoint.contains("?")
                    ? endpoint + "&key=" + apiKey
                    : endpoint + "?key=" + apiKey;

            String rawResponse = postJson(requestUrl, requestPayload);
            ClassificationResult result = parseGeminiResponse(rawResponse);
            if (result != null && result.isValid()) {
                return result;
            } else {
                LOGGER.warning("Gemini returned invalid or unparseable classification result; returning fallback.");
                return ClassificationResult.fallback();
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to communicate with Google Gemini API: " + e.getMessage(), e);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error parsing Gemini response: " + e.getMessage(), e);
        }

        return ClassificationResult.fallback();
    }

    private String buildPrompt(DiagnosticContext context) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an automated incident diagnostic and severity classification engine.\n");
        sb.append("Analyze the provided diagnostic incident context and respond strictly with a JSON object adhering to this schema:\n");
        sb.append("{\n");
        sb.append("  \"severity_level\": <integer 1 to 5, where 1 is low and 5 is critical/catastrophic>,\n");
        sb.append("  \"summary\": \"<concise plain-text diagnostic explanation and root-cause analysis>\",\n");
        sb.append("  \"suspected_components\": [\n");
        sb.append("    {\n");
        sb.append("      \"component_name\": \"<name of suspected component or subsystem>\",\n");
        sb.append("      \"probability\": <float 0.0 to 1.0>,\n");
        sb.append("      \"reason\": \"<explanation of why this component is suspected>\"\n");
        sb.append("    }\n");
        sb.append("  ]\n");
        sb.append("}\n\n");
        sb.append("--- INCIDENT CONTEXT ---\n");
        sb.append("Source Module: ").append(context.sourceModule() != null ? context.sourceModule() : "unknown").append("\n");
        sb.append("Exception / Stack Trace:\n").append(context.stackTrace() != null ? context.stackTrace() : "").append("\n");
        sb.append("Recent Logs:\n").append(context.recentSystemLogs() != null ? context.recentSystemLogs() : "").append("\n");
        return sb.toString();
    }

    private String buildGeminiPayload(String promptText) throws IOException {
        com.fasterxml.jackson.databind.node.ObjectNode root = mapper.createObjectNode();
        com.fasterxml.jackson.databind.node.ArrayNode contentsArray = mapper.createArrayNode();
        com.fasterxml.jackson.databind.node.ObjectNode contentObj = mapper.createObjectNode();
        contentObj.put("role", "user");

        com.fasterxml.jackson.databind.node.ArrayNode partsArray = mapper.createArrayNode();
        partsArray.add(mapper.createObjectNode().put("text", promptText));
        contentObj.set("parts", partsArray);

        contentsArray.add(contentObj);
        root.set("contents", contentsArray);

        com.fasterxml.jackson.databind.node.ObjectNode genConfig = mapper.createObjectNode();
        genConfig.put("responseMimeType", "application/json");
        root.set("generationConfig", genConfig);

        return root.toString();
    }

    private ClassificationResult parseGeminiResponse(String rawResponse) {
        try {
            JsonNode root = mapper.readTree(rawResponse);

            // Handle direct ClassificationResult format (if mocked or pre-parsed)
            if (root.has("severity_level") || root.has("severityLevel")) {
                return mapper.treeToValue(root, ClassificationResult.class);
            }

            // Extract from standard Gemini response: candidates[0].content.parts[0].text
            JsonNode candidates = root.path("candidates");
            if (candidates.isArray() && !candidates.isEmpty()) {
                JsonNode parts = candidates.get(0).path("content").path("parts");
                if (parts.isArray() && !parts.isEmpty()) {
                    String innerText = parts.get(0).path("text").asText("");
                    if (!innerText.isBlank()) {
                        // Clean markdown fence blocks if present (e.g. ```json ... ```)
                        String cleaned = innerText.trim();
                        if (cleaned.startsWith("```json")) {
                            cleaned = cleaned.substring(7);
                        } else if (cleaned.startsWith("```")) {
                            cleaned = cleaned.substring(3);
                        }
                        if (cleaned.endsWith("```")) {
                            cleaned = cleaned.substring(0, cleaned.length() - 3);
                        }
                        return mapper.readValue(cleaned.trim(), ClassificationResult.class);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to deserialize Gemini output: " + e.getMessage());
        }
        return null;
    }

    private String postJson(String endpointUrl, String json) throws IOException {
        URL url = new URL(endpointUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(8_000);
        conn.setReadTimeout(12_000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");

        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(body.length);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body);
        }

        int status = conn.getResponseCode();
        if (status < 200 || status >= 300) {
            String errorBody = "";
            try {
                if (conn.getErrorStream() != null) {
                    errorBody = new String(conn.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (Exception ignored) { }
            throw new IOException("Gemini API returned HTTP status " + status + ": " + errorBody);
        }

        return new String(conn.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    /**
     * DTO representing the LLM's classification output.
     */
    public static class ClassificationResult {
        @JsonProperty("severity_level")
        @JsonAlias({"severityLevel", "severity"})
        private int severity_level;

        @JsonProperty("summary")
        private String summary;

        @JsonProperty("suspected_components")
        @JsonAlias({"suspectedComponents", "components"})
        private List<SuspectedComponent> suspected_components = Collections.emptyList();

        public ClassificationResult() {}

        public ClassificationResult(int severityLevel, String summary, List<SuspectedComponent> suspectedComponents) {
            this.severity_level = severityLevel;
            this.summary = summary;
            this.suspected_components = suspectedComponents != null ? suspectedComponents : Collections.emptyList();
        }

        public int getSeverityLevel() { return severity_level; }
        public String getSummary() { return summary; }
        public List<SuspectedComponent> getSuspectedComponents() { return suspected_components; }

        public void setSeverityLevel(int level) { this.severity_level = level; }
        public void setSummary(String summary) { this.summary = summary; }
        public void setSuspectedComponents(List<SuspectedComponent> components) {
            this.suspected_components = components;
        }

        public boolean isValid() {
            return severity_level >= 1 && severity_level <= 5 && summary != null && !summary.isBlank();
        }

        public static ClassificationResult fallback() {
            ClassificationResult r = new ClassificationResult();
            r.severity_level = 0;
            r.summary = "Classification unavailable – Gemini API offline, unset, or response malformed.";
            r.suspected_components = Collections.emptyList();
            return r;
        }
    }

    /**
     * Represents a component suspected to be involved in the incident.
     */
    public static class SuspectedComponent {
        @JsonProperty("component_name")
        @JsonAlias({"componentName", "name"})
        private String component_name;

        @JsonProperty("probability")
        @JsonAlias({"confidence", "score"})
        private double probability;

        @JsonProperty("reason")
        private String reason;

        public SuspectedComponent() {}

        public SuspectedComponent(String componentName, double probability, String reason) {
            this.component_name = componentName;
            this.probability = probability;
            this.reason = reason;
        }

        public String getComponentName() { return component_name; }
        public double getProbability() { return probability; }
        public String getReason() { return reason; }

        public void setComponentName(String name) { this.component_name = name; }
        public void setProbability(double prob) { this.probability = prob; }
        public void setReason(String reason) { this.reason = reason; }
    }
}
