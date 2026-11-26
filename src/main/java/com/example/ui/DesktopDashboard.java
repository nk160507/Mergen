package com.example.ui;

import com.example.build.BuildProcessManager;
import com.example.build.OnErrorCapturedListener;
import com.example.database.Developer;
import com.example.database.DeveloperRepository;
import com.example.database.ErrorHistoryDao;
import com.example.database.IncidentNotificationDao;
import com.example.diagnostics.DiagnosticContext;
import com.example.diagnostics.IncidentOrchestrator;
import com.example.diagnostics.IncidentReport;
import com.example.diagnostics.LlmSeverityClassifier;
import com.example.diagnostics.SuspectedComponent;
import com.example.parser.ErrorParser;
import com.example.parser.ErrorRecord;
import com.example.parser.LogParser;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * Desktop Dashboard containing:
 * 1. Legacy Console Watcher &amp; External Log Scanner.
 * 2. Automated Incident Triage &amp; Diagnostics with Live Dispatch Summary Cards.
 * 3. On-Call Developers Directory &amp; Notification Audit History from MySQL.
 */
public class DesktopDashboard extends JFrame {
    private static final Logger LOGGER = Logger.getLogger(DesktopDashboard.class.getName());
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final IncidentOrchestrator orchestrator;
    private final ErrorHistoryDao errorHistoryDao;
    private final DeveloperRepository developerRepository;
    private final IncidentNotificationDao incidentNotificationDao;

    // Main Tabbed Pane
    private JTabbedPane tabbedPane;

    // -------------------------------------------------------------------------
    // Tab 1 Components (Console Watcher & External Log Scanner)
    // -------------------------------------------------------------------------
    private JTextField commandField;
    private JButton runBuildBtn;
    private JButton stopBuildBtn;

    private JTextField appDirField;
    private JButton browseAppDirBtn;
    private JTextField appNameField;
    private JButton scanLogsBtn;
    private JLabel scanStatusLabel;

    private JTextArea rawLogArea;
    private JButton parseRawBtn;
    private JTable errorsTable;
    private DefaultTableModel errorsTableModel;
    private JTextArea errorDetailArea;
    private JButton forwardToTriageBtn;
    private BuildProcessManager currentBuildManager;
    private final List<ErrorRecord> capturedErrors = new ArrayList<>();

    // -------------------------------------------------------------------------
    // Single-LLM (Google Gemini) Inference & Explanation Panel
    // -------------------------------------------------------------------------
    private final LlmSeverityClassifier llmClassifier;
    private JLabel geminiModelLabel;
    private JLabel geminiApiStatusBadge;
    private JButton runGeminiInferenceBtn;
    private JProgressBar geminiInferenceProgress;
    private JLabel geminiSeverityBadge;
    private JLabel geminiRecurrenceBadge;
    private JTextArea geminiExplanationArea;
    private JPanel geminiComponentsListPanel;
    private JTextArea geminiRawTraceArea;

    // -------------------------------------------------------------------------
    // Tab 2 Components (Incident Triage & Diagnostics + Dispatch Summary)
    // -------------------------------------------------------------------------
    private JTextField sourceModuleField;
    private JTextArea stackTraceArea;
    private JTextArea systemLogsArea;
    private JButton runDiagnosticsBtn;
    private JProgressBar progressBar;
    private JTextArea liveStatusArea;
    private JTable historyTable;
    private DefaultTableModel historyTableModel;
    private JButton openBrowserBtn;
    private final List<IncidentOrchestrator.OrchestrationResult> incidentHistory = new ArrayList<>();

    // Summary Card Panel for dispatched notifications
    private JPanel dispatchSummaryCard;
    private JLabel summaryCardTitle;
    private JLabel summaryCardStatusBadge;
    private JPanel summaryCardRecipientsList;
    private JButton summaryCardOpenWebBtn;
    private JButton summaryCardViewDevsBtn;

    // -------------------------------------------------------------------------
    // Tab 3 Components (On-Call Developers & Notification Logs)
    // -------------------------------------------------------------------------
    private JTable developersTable;
    private DefaultTableModel developersTableModel;
    private JTable notificationHistoryTable;
    private DefaultTableModel notificationHistoryTableModel;
    private JLabel devStatsLabel;
    private JLabel notifFilterLabel;
    private JButton refreshDevsBtn;
    private final List<Developer> cachedDevelopers = new ArrayList<>();
    private final List<IncidentNotificationDao.NotificationRecord> cachedNotifications = new ArrayList<>();

    public DesktopDashboard() {
        this(new IncidentOrchestrator(), new ErrorHistoryDao(), new DeveloperRepository(), new IncidentNotificationDao());
    }

    public DesktopDashboard(IncidentOrchestrator orchestrator) {
        this(orchestrator, new ErrorHistoryDao(), new DeveloperRepository(), new IncidentNotificationDao());
    }

    public DesktopDashboard(IncidentOrchestrator orchestrator, ErrorHistoryDao errorHistoryDao) {
        this(orchestrator, errorHistoryDao, new DeveloperRepository(), new IncidentNotificationDao());
    }

    public DesktopDashboard(IncidentOrchestrator orchestrator,
                            ErrorHistoryDao errorHistoryDao,
                            DeveloperRepository developerRepository,
                            IncidentNotificationDao incidentNotificationDao) {
        super("Compiler Error Translator & Incident Triage System");
        this.orchestrator = orchestrator != null ? orchestrator : new IncidentOrchestrator();
        this.llmClassifier = this.orchestrator.getLlmClassifier() != null
                ? this.orchestrator.getLlmClassifier()
                : new LlmSeverityClassifier();
        this.errorHistoryDao = errorHistoryDao != null ? errorHistoryDao : new ErrorHistoryDao();
        this.developerRepository = developerRepository != null ? developerRepository : new DeveloperRepository();
        this.incidentNotificationDao = incidentNotificationDao != null ? incidentNotificationDao : new IncidentNotificationDao();

        initLookAndFeel();
        initComponents();

        setSize(1240, 850);
        setMinimumSize(new Dimension(950, 700));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        // Pre-load on-call developers & notification records asynchronously
        refreshDevelopersAndNotifications();
    }

    private void initLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Fallback to default Swing look
        }
    }

    private void initComponents() {
        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(new Font("Segoe UI", Font.BOLD, 13));

        // Tab 1: Legacy Console Watcher & External Log Scanner
        JPanel tab1 = createConsoleWatcherTab();
        tabbedPane.addTab("Legacy Console Watcher & Log Scanner", tab1);

        // Tab 2: Incident Triage & Diagnostics
        JPanel tab2 = createIncidentTriageTab();
        tabbedPane.addTab("Incident Triage & Diagnostics", tab2);

        // Tab 3: On-Call Developers & Notification Logs
        JPanel tab3 = createDevelopersTab();
        tabbedPane.addTab("On-Call Developers & Notification History", tab3);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(tabbedPane, BorderLayout.CENTER);
    }

    // =========================================================================
    // Tab 1: Legacy Console Watcher & External Log Scanner
    // =========================================================================
    private JPanel createConsoleWatcherTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(10, 10, 10, 10));

        // Container for Top Configuration Panels (Build execution + External log scanner)
        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));

        // Top Section A: Build Command & Process Execution
        JPanel buildPanel = new JPanel(new BorderLayout(6, 6));
        buildPanel.setBorder(new TitledBorder("Build Process Execution"));

        JPanel cmdRow = new JPanel(new BorderLayout(6, 6));
        cmdRow.add(new JLabel("Build Command: "), BorderLayout.WEST);
        commandField = new JTextField("javac -d target/classes src/main/java/com/example/Main.java");
        commandField.setFont(new Font("Consolas", Font.PLAIN, 12));
        cmdRow.add(commandField, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        runBuildBtn = new JButton("Run Build Stream");
        runBuildBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        runBuildBtn.addActionListener(e -> startBuildStream());

        stopBuildBtn = new JButton("Stop Build");
        stopBuildBtn.setEnabled(false);
        stopBuildBtn.addActionListener(e -> stopBuildStream());

        btnPanel.add(runBuildBtn);
        btnPanel.add(stopBuildBtn);
        cmdRow.add(btnPanel, BorderLayout.EAST);
        buildPanel.add(cmdRow, BorderLayout.CENTER);
        topContainer.add(buildPanel);

        // Top Section B: External Application Directory Picker & Log Scanner
        JPanel scannerPanel = new JPanel(new BorderLayout(6, 6));
        scannerPanel.setBorder(new TitledBorder("External Application Directory & Log Scanner"));

        JPanel pickerRow = new JPanel(new BorderLayout(6, 6));
        pickerRow.add(new JLabel("App Folder / Log File: "), BorderLayout.WEST);

        appDirField = new JTextField();
        appDirField.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        appDirField.setToolTipText("Select an external application folder or log file on your system to scan");
        pickerRow.add(appDirField, BorderLayout.CENTER);

        JPanel pickerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        browseAppDirBtn = new JButton("📁 Browse...");
        browseAppDirBtn.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        browseAppDirBtn.addActionListener(e -> browseForAppDirectory());

        pickerActions.add(browseAppDirBtn);
        pickerActions.add(new JLabel("Target App Name:"));

        appNameField = new JTextField("ExternalApp", 12);
        appNameField.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pickerActions.add(appNameField);

        scanLogsBtn = new JButton("🔍 Scan Application Logs");
        scanLogsBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        scanLogsBtn.setBackground(new Color(230, 240, 255));
        scanLogsBtn.addActionListener(e -> scanApplicationLogs());
        pickerActions.add(scanLogsBtn);

        pickerRow.add(pickerActions, BorderLayout.EAST);
        scannerPanel.add(pickerRow, BorderLayout.CENTER);

        scanStatusLabel = new JLabel("Select an application folder or log file to scan for error signatures and check MySQL error_history.");
        scanStatusLabel.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        scanStatusLabel.setForeground(new Color(90, 100, 115));
        scannerPanel.add(scanStatusLabel, BorderLayout.SOUTH);

        topContainer.add(Box.createVerticalStrut(4));
        topContainer.add(scannerPanel);

        // Split Pane: Upper is Raw Input / Stream, Lower is Split View of Errors & Explanations
        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        mainSplit.setResizeWeight(0.35);

        // Raw Console Input Panel
        JPanel rawInputPanel = new JPanel(new BorderLayout(4, 4));
        rawInputPanel.setBorder(new TitledBorder("Console Stream & Raw Error Intake"));
        rawLogArea = new JTextArea();
        rawLogArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        rawLogArea.setText("Main.java:15: error: incompatible types: String cannot be converted to int\n" +
                "    int port = \"8080\";\n" +
                "               ^\n" +
                "AuthFilter.java:42: error: cannot find symbol\n" +
                "  symbol:   class TokenDecoder\n" +
                "  location: class com.example.auth.AuthFilter");
        JScrollPane rawScroll = new JScrollPane(rawLogArea);
        rawInputPanel.add(rawScroll, BorderLayout.CENTER);

        JPanel rawActions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        parseRawBtn = new JButton("Parse Text Input");
        parseRawBtn.addActionListener(e -> parseRawText());
        rawActions.add(parseRawBtn);
        rawInputPanel.add(rawActions, BorderLayout.SOUTH);

        // Errors & Explanation split
        JSplitPane errorSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        errorSplit.setResizeWeight(0.55);

        // Errors Table
        JPanel tablePanel = new JPanel(new BorderLayout(4, 4));
        tablePanel.setBorder(new TitledBorder("Parsed Error Records & Recurrence"));

        String[] cols = {"File / Source", "Line", "Category / Status", "Message Preview"};
        errorsTableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        errorsTable = new JTable(errorsTableModel);
        errorsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        errorsTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        errorsTable.setRowHeight(22);
        errorsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = errorsTable.getSelectedRow();
                showErrorDetail(row);
            }
        });
        tablePanel.add(new JScrollPane(errorsTable), BorderLayout.CENTER);

        // Single-LLM (Google Gemini) Inference & Triage Dispatch Panel
        JPanel detailPanel = createSingleLlmInferencePanel();

        errorSplit.setLeftComponent(tablePanel);
        errorSplit.setRightComponent(detailPanel);

        mainSplit.setTopComponent(rawInputPanel);
        mainSplit.setBottomComponent(errorSplit);

        panel.add(topContainer, BorderLayout.NORTH);
        panel.add(mainSplit, BorderLayout.CENTER);
        return panel;
    }

    private void browseForAppDirectory() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select External Application Directory or Log File");
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);

        String currentPath = appDirField.getText().trim();
        if (!currentPath.isEmpty()) {
            File currentFile = new File(currentPath);
            if (currentFile.exists()) {
                chooser.setCurrentDirectory(currentFile.isDirectory() ? currentFile : currentFile.getParentFile());
            }
        }

        int result = chooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            appDirField.setText(selected.getAbsolutePath());
            if (selected.isDirectory()) {
                appNameField.setText(selected.getName());
            } else {
                File parent = selected.getParentFile();
                if (parent != null) {
                    appNameField.setText(parent.getName());
                }
            }
            scanApplicationLogs();
        }
    }

    private void scanApplicationLogs() {
        String path = appDirField.getText().trim();
        if (path.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please select an external application directory or log file first.", "Notice", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        File target = new File(path);
        if (!target.exists()) {
            JOptionPane.showMessageDialog(this, "The specified path does not exist:\n" + path, "Path Not Found", JOptionPane.ERROR_MESSAGE);
            return;
        }

        scanStatusLabel.setText("Scanning log files in " + target.getName() + "...");
        scanLogsBtn.setEnabled(false);

        SwingWorker<List<ErrorRecord>, Void> worker = new SwingWorker<>() {
            private int filesScanned = 0;
            private int recurringCount = 0;
            private final StringBuilder previewText = new StringBuilder();

            @Override
            protected List<ErrorRecord> doInBackground() {
                List<File> logFiles = LogParser.scanLogFiles(target);
                filesScanned = logFiles.size();
                List<ErrorRecord> extracted = new ArrayList<>();
                String appName = appNameField.getText().trim();

                for (File logFile : logFiles) {
                    try {
                        String content = LogParser.readLogFile(logFile);
                        if (previewText.length() < 8000) {
                            previewText.append("=== LOG FILE: ").append(logFile.getName()).append(" ===\n");
                            if (content.length() > 2500) {
                                previewText.append(content, 0, 2500).append("\n...[truncated for preview]...\n\n");
                            } else {
                                previewText.append(content).append("\n\n");
                            }
                        }

                        List<ErrorRecord> records = LogParser.parseLogContent(content, logFile.getName());
                        for (ErrorRecord rec : records) {
                            // Check error_history table in MySQL for recurrence
                            ErrorHistoryDao.ErrorSignatureStatus status =
                                    errorHistoryDao.checkSignature(rec.getNormalizedSignature());
                            boolean isRecurring = status.isRecurring();
                            int count = status.getOccurrenceCount();
                            if (isRecurring) {
                                recurringCount++;
                            }
                            extracted.add(new ErrorRecord(
                                    rec.getFileName(),
                                    rec.getLineNumber(),
                                    rec.getRawMessage(),
                                    rec.getErrorCategory(),
                                    rec.getPlainExplanation(),
                                    rec.getNormalizedSignature(),
                                    isRecurring,
                                    isRecurring ? count : 1
                            ));
                        }
                    } catch (Exception e) {
                        LOGGER.warning("Error reading log file " + logFile.getAbsolutePath() + ": " + e.getMessage());
                    }
                }
                return extracted;
            }

            @Override
            protected void done() {
                scanLogsBtn.setEnabled(true);
                try {
                    List<ErrorRecord> records = get();
                    clearErrors();
                    rawLogArea.setText(previewText.toString());

                    for (ErrorRecord rec : records) {
                        addErrorRecord(rec);
                    }

                    String msg = String.format("Scanned %d log file(s). Discovered %d error(s) (%d recurring in MySQL error_history).",
                            filesScanned, records.size(), recurringCount);
                    scanStatusLabel.setText(msg);

                    if (records.isEmpty()) {
                        errorDetailArea.setText("No errors or stack traces detected in scanned log files.");
                    }
                } catch (Exception e) {
                    scanStatusLabel.setText("Scan failed: " + e.getMessage());
                }
            }
        };

        worker.execute();
    }

    private void startBuildStream() {
        String cmdStr = commandField.getText().trim();
        if (cmdStr.isEmpty()) return;

        List<String> cmdParts = Arrays.asList(cmdStr.split("\\s+"));
        runBuildBtn.setEnabled(false);
        stopBuildBtn.setEnabled(true);
        rawLogArea.setText("[BUILD] Launching: " + cmdStr + "\n");
        clearErrors();

        OnErrorCapturedListener listener = record -> SwingUtilities.invokeLater(() -> addErrorRecord(record));

        currentBuildManager = new BuildProcessManager(cmdParts, Path.of("."), listener);
        new Thread(() -> {
            try {
                currentBuildManager.start();
            } finally {
                SwingUtilities.invokeLater(() -> {
                    runBuildBtn.setEnabled(true);
                    stopBuildBtn.setEnabled(false);
                });
            }
        }).start();
    }

    private void stopBuildStream() {
        if (currentBuildManager != null) {
            currentBuildManager.stop();
            rawLogArea.append("\n[BUILD] Build process terminated by user.\n");
            runBuildBtn.setEnabled(true);
            stopBuildBtn.setEnabled(false);
        }
    }

    private void parseRawText() {
        clearErrors();
        String text = rawLogArea.getText();
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            if (line.isBlank()) continue;
            ErrorRecord record = ErrorParser.parse(line);
            if (!"unknown".equalsIgnoreCase(record.getFileName())) {
                String sig = LogParser.generateNormalizedSignature(record.getRawMessage());
                ErrorHistoryDao.ErrorSignatureStatus status = errorHistoryDao.checkSignature(sig);
                ErrorRecord enriched = new ErrorRecord(
                        record.getFileName(),
                        record.getLineNumber(),
                        record.getRawMessage(),
                        record.getErrorCategory(),
                        record.getPlainExplanation(),
                        sig,
                        status.isRecurring(),
                        status.isRecurring() ? status.getOccurrenceCount() : 1
                );
                addErrorRecord(enriched);
            }
        }
        if (capturedErrors.isEmpty()) {
            errorDetailArea.setText("No compiler errors matching standard javac syntax were found.");
        }
    }

    private void addErrorRecord(ErrorRecord record) {
        capturedErrors.add(record);
        String categoryWithBadge = record.isRecurring()
                ? record.getErrorCategory() + " ⚠️ [RECURRING x" + record.getFrequencyCount() + "]"
                : record.getErrorCategory();

        String lineStr = record.getLineNumber() > 0 ? String.valueOf(record.getLineNumber()) : "-";
        String firstLine = record.getRawMessage().split("\\r?\\n")[0];

        errorsTableModel.addRow(new Object[]{
                record.getFileName(),
                lineStr,
                categoryWithBadge,
                firstLine
        });
        if (errorsTable.getRowCount() == 1) {
            errorsTable.setRowSelectionInterval(0, 0);
        }
    }

    private JPanel createSingleLlmInferencePanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(new TitledBorder("Single-LLM Diagnostic Inference (Google Gemini) & Triage Dispatch"));
        panel.setBackground(Color.WHITE);

        // Header Panel
        JPanel headerPanel = new JPanel();
        headerPanel.setLayout(new BoxLayout(headerPanel, BoxLayout.Y_AXIS));
        headerPanel.setBackground(Color.WHITE);
        headerPanel.setBorder(new EmptyBorder(4, 6, 4, 6));

        JPanel topRow = new JPanel(new BorderLayout(6, 4));
        topRow.setBackground(Color.WHITE);

        geminiModelLabel = new JLabel("Model: Google Gemini (gemini-1.5-flash)");
        geminiModelLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        geminiModelLabel.setForeground(new Color(40, 50, 70));

        boolean apiKeyOk = llmClassifier.isApiKeyConfigured();
        geminiApiStatusBadge = new JLabel(apiKeyOk ? "✓ Gemini API: Active" : "⚠ Gemini API: Placeholder Key (Fallback Mode)");
        geminiApiStatusBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        geminiApiStatusBadge.setForeground(apiKeyOk ? new Color(24, 134, 75) : new Color(180, 100, 20));

        topRow.add(geminiModelLabel, BorderLayout.WEST);
        topRow.add(geminiApiStatusBadge, BorderLayout.EAST);
        headerPanel.add(topRow);
        headerPanel.add(Box.createVerticalStrut(4));

        JPanel actionRow = new JPanel(new BorderLayout(6, 4));
        actionRow.setBackground(Color.WHITE);

        runGeminiInferenceBtn = new JButton("⚡ Run Gemini Inference");
        runGeminiInferenceBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        runGeminiInferenceBtn.setBackground(new Color(24, 115, 204));
        runGeminiInferenceBtn.setForeground(Color.WHITE);
        runGeminiInferenceBtn.setFocusPainted(false);
        runGeminiInferenceBtn.setEnabled(false);
        runGeminiInferenceBtn.addActionListener(e -> {
            int row = errorsTable.getSelectedRow();
            if (row >= 0 && row < capturedErrors.size()) {
                runGeminiInferenceAsync(capturedErrors.get(row));
            }
        });

        geminiInferenceProgress = new JProgressBar();
        geminiInferenceProgress.setStringPainted(true);
        geminiInferenceProgress.setString("Ready for inference");
        geminiInferenceProgress.setIndeterminate(false);

        actionRow.add(runGeminiInferenceBtn, BorderLayout.WEST);
        actionRow.add(geminiInferenceProgress, BorderLayout.CENTER);
        headerPanel.add(actionRow);

        // Status banner: Severity and Recurrence badges
        JPanel bannerPanel = new JPanel(new BorderLayout(6, 4));
        bannerPanel.setBackground(Color.WHITE);
        bannerPanel.setBorder(new EmptyBorder(4, 0, 4, 0));

        geminiSeverityBadge = new JLabel("SEVERITY: STANDBY");
        geminiSeverityBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        geminiSeverityBadge.setOpaque(true);
        geminiSeverityBadge.setBackground(new Color(235, 240, 248));
        geminiSeverityBadge.setForeground(new Color(60, 70, 85));
        geminiSeverityBadge.setBorder(new EmptyBorder(3, 8, 3, 8));

        geminiRecurrenceBadge = new JLabel("RECURRENCE: NO ERROR SELECTED");
        geminiRecurrenceBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        geminiRecurrenceBadge.setOpaque(true);
        geminiRecurrenceBadge.setBackground(new Color(245, 245, 245));
        geminiRecurrenceBadge.setForeground(new Color(90, 100, 110));
        geminiRecurrenceBadge.setBorder(new EmptyBorder(3, 8, 3, 8));

        bannerPanel.add(geminiSeverityBadge, BorderLayout.WEST);
        bannerPanel.add(geminiRecurrenceBadge, BorderLayout.EAST);
        headerPanel.add(bannerPanel);

        panel.add(headerPanel, BorderLayout.NORTH);

        // Center Content: Vertical split with AI Explanation on top, Suspected Components & Raw Trace on bottom
        JSplitPane centerSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        centerSplit.setResizeWeight(0.50);

        // Upper: Gemini AI Explanation & Summary
        JPanel explanationPanel = new JPanel(new BorderLayout(4, 4));
        explanationPanel.setBorder(new TitledBorder("Gemini AI Root-Cause Explanation & Plain Translation"));
        explanationPanel.setBackground(Color.WHITE);

        geminiExplanationArea = new JTextArea();
        geminiExplanationArea.setEditable(false);
        geminiExplanationArea.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        geminiExplanationArea.setLineWrap(true);
        geminiExplanationArea.setWrapStyleWord(true);
        geminiExplanationArea.setText("Select a parsed error from the table above to trigger single-LLM inference with Google Gemini.");
        errorDetailArea = geminiExplanationArea; // Maintain backwards-compatibility
        explanationPanel.add(new JScrollPane(geminiExplanationArea), BorderLayout.CENTER);
        centerSplit.setTopComponent(explanationPanel);

        // Lower: Horizontal split between Suspected Components and Raw Trace / Normalized Signature
        JSplitPane detailsSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        detailsSplit.setResizeWeight(0.50);

        JPanel compWrapper = new JPanel(new BorderLayout(4, 4));
        compWrapper.setBorder(new TitledBorder("Suspected Components & Confidence"));
        compWrapper.setBackground(Color.WHITE);

        geminiComponentsListPanel = new JPanel();
        geminiComponentsListPanel.setLayout(new BoxLayout(geminiComponentsListPanel, BoxLayout.Y_AXIS));
        geminiComponentsListPanel.setBackground(Color.WHITE);
        geminiComponentsListPanel.setBorder(new EmptyBorder(4, 4, 4, 4));

        JLabel compPlaceholder = new JLabel("<html><i>No components analyzed yet.<br>Select an error to inspect root-cause confidence.</i></html>");
        compPlaceholder.setForeground(new Color(120, 130, 145));
        geminiComponentsListPanel.add(compPlaceholder);

        compWrapper.add(new JScrollPane(geminiComponentsListPanel), BorderLayout.CENTER);
        detailsSplit.setLeftComponent(compWrapper);

        JPanel traceWrapper = new JPanel(new BorderLayout(4, 4));
        traceWrapper.setBorder(new TitledBorder("Raw Error Message & Normalized Signature"));
        traceWrapper.setBackground(Color.WHITE);

        geminiRawTraceArea = new JTextArea();
        geminiRawTraceArea.setEditable(false);
        geminiRawTraceArea.setFont(new Font("Consolas", Font.PLAIN, 11));
        geminiRawTraceArea.setLineWrap(true);
        geminiRawTraceArea.setWrapStyleWord(true);
        traceWrapper.add(new JScrollPane(geminiRawTraceArea), BorderLayout.CENTER);
        detailsSplit.setRightComponent(traceWrapper);

        centerSplit.setBottomComponent(detailsSplit);
        panel.add(centerSplit, BorderLayout.CENTER);

        // Bottom Dispatch
        forwardToTriageBtn = new JButton("Forward Selected to Incident Triage ➔");
        forwardToTriageBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        forwardToTriageBtn.setEnabled(false);
        forwardToTriageBtn.addActionListener(e -> forwardSelectedToTriage());
        panel.add(forwardToTriageBtn, BorderLayout.SOUTH);

        return panel;
    }

    private void clearErrors() {
        capturedErrors.clear();
        errorsTableModel.setRowCount(0);
        if (geminiExplanationArea != null) {
            geminiExplanationArea.setText("");
        }
        if (geminiRawTraceArea != null) {
            geminiRawTraceArea.setText("");
        }
        if (geminiComponentsListPanel != null) {
            geminiComponentsListPanel.removeAll();
            geminiComponentsListPanel.revalidate();
            geminiComponentsListPanel.repaint();
        }
        if (geminiSeverityBadge != null) {
            geminiSeverityBadge.setText("SEVERITY: STANDBY");
            geminiSeverityBadge.setBackground(new Color(235, 240, 248));
            geminiSeverityBadge.setForeground(new Color(60, 70, 85));
        }
        if (geminiRecurrenceBadge != null) {
            geminiRecurrenceBadge.setText("RECURRENCE: NO ERROR SELECTED");
            geminiRecurrenceBadge.setBackground(new Color(245, 245, 245));
            geminiRecurrenceBadge.setForeground(new Color(90, 100, 110));
        }
        if (runGeminiInferenceBtn != null) {
            runGeminiInferenceBtn.setEnabled(false);
        }
        if (forwardToTriageBtn != null) {
            forwardToTriageBtn.setEnabled(false);
        }
    }

    private void showErrorDetail(int row) {
        if (row >= 0 && row < capturedErrors.size()) {
            ErrorRecord rec = capturedErrors.get(row);

            // Update recurrence badge
            if (rec.isRecurring()) {
                geminiRecurrenceBadge.setText("⚠️ RECURRING ERROR (x" + rec.getFrequencyCount() + " in MySQL error_history)");
                geminiRecurrenceBadge.setBackground(new Color(255, 235, 230));
                geminiRecurrenceBadge.setForeground(new Color(185, 45, 30));
            } else {
                geminiRecurrenceBadge.setText("✓ FIRST OCCURRENCE (Not yet recurring in error_history)");
                geminiRecurrenceBadge.setBackground(new Color(235, 248, 238));
                geminiRecurrenceBadge.setForeground(new Color(25, 130, 65));
            }

            // Raw trace details
            StringBuilder sb = new StringBuilder();
            sb.append("File: ").append(rec.getFileName());
            if (rec.getLineNumber() > 0) sb.append(" : Line ").append(rec.getLineNumber());
            sb.append("\nCategory: ").append(rec.getErrorCategory());
            if (rec.getNormalizedSignature() != null && !rec.getNormalizedSignature().isBlank()) {
                sb.append("\n\nNormalized Signature:\n").append(rec.getNormalizedSignature());
            }
            sb.append("\n\nRaw Trace:\n").append(rec.getRawMessage());
            geminiRawTraceArea.setText(sb.toString());

            runGeminiInferenceBtn.setEnabled(true);
            forwardToTriageBtn.setEnabled(true);

            // Trigger asynchronous single-LLM inference with Gemini
            runGeminiInferenceAsync(rec);
        } else {
            clearErrors();
        }
    }

    private void runGeminiInferenceAsync(ErrorRecord rec) {
        if (rec == null) return;

        runGeminiInferenceBtn.setEnabled(false);
        geminiInferenceProgress.setIndeterminate(true);
        geminiInferenceProgress.setString("Inferencing with Google Gemini...");

        String targetApp = appNameField != null && !appNameField.getText().trim().isEmpty()
                ? appNameField.getText().trim()
                : rec.getFileName();

        DiagnosticContext ctx = new DiagnosticContext(
                Instant.now(),
                targetApp,
                rec.getRawMessage(),
                "Category: " + rec.getErrorCategory() + "\nNormalized Signature: " + rec.getNormalizedSignature()
        );

        SwingWorker<LlmSeverityClassifier.ClassificationResult, Void> worker = new SwingWorker<>() {
            @Override
            protected LlmSeverityClassifier.ClassificationResult doInBackground() {
                return llmClassifier.inferDiagnosis(ctx);
            }

            @Override
            protected void done() {
                try {
                    LlmSeverityClassifier.ClassificationResult result = get();
                    displayGeminiInferenceResult(rec, result);
                } catch (Exception e) {
                    LOGGER.warning("Gemini inference background task failed: " + e.getMessage());
                    displayGeminiInferenceResult(rec, llmClassifier.synthesizeGeminiAssessment(ctx));
                } finally {
                    geminiInferenceProgress.setIndeterminate(false);
                    geminiInferenceProgress.setString("Inference Complete");
                    runGeminiInferenceBtn.setEnabled(true);
                }
            }
        };

        worker.execute();
    }

    private void displayGeminiInferenceResult(ErrorRecord rec, LlmSeverityClassifier.ClassificationResult result) {
        int sev = (result != null && result.getSeverityLevel() > 0) ? result.getSeverityLevel() : 3;
        geminiSeverityBadge.setText("SEVERITY " + sev + "/5");
        switch (sev) {
            case 1 -> { geminiSeverityBadge.setBackground(new Color(40, 167, 69)); geminiSeverityBadge.setForeground(Color.WHITE); }
            case 2 -> { geminiSeverityBadge.setBackground(new Color(133, 196, 76)); geminiSeverityBadge.setForeground(Color.WHITE); }
            case 3 -> { geminiSeverityBadge.setBackground(new Color(253, 126, 20)); geminiSeverityBadge.setForeground(Color.WHITE); }
            case 4 -> { geminiSeverityBadge.setBackground(new Color(232, 89, 44)); geminiSeverityBadge.setForeground(Color.WHITE); }
            case 5 -> { geminiSeverityBadge.setBackground(new Color(220, 53, 69)); geminiSeverityBadge.setForeground(Color.WHITE); }
            default -> { geminiSeverityBadge.setBackground(Color.LIGHT_GRAY); geminiSeverityBadge.setForeground(Color.BLACK); }
        }

        StringBuilder expl = new StringBuilder();
        if (result != null && result.getSummary() != null && !result.getSummary().isBlank()) {
            expl.append(result.getSummary()).append("\n\n");
        }
        expl.append("【Compiler & Runtime Explanation】\n")
            .append(rec.getPlainExplanation());
        geminiExplanationArea.setText(expl.toString());
        geminiExplanationArea.setCaretPosition(0);

        // Populate suspected components
        geminiComponentsListPanel.removeAll();
        List<LlmSeverityClassifier.SuspectedComponent> comps = (result != null && result.getSuspectedComponents() != null && !result.getSuspectedComponents().isEmpty())
                ? result.getSuspectedComponents()
                : List.of(
                    new LlmSeverityClassifier.SuspectedComponent(rec.getFileName(), 0.80, "Direct source file where compiler or runtime error was observed"),
                    new LlmSeverityClassifier.SuspectedComponent("CoreEngine", 0.65, "Subsystem associated with error category: " + rec.getErrorCategory())
                );

        for (LlmSeverityClassifier.SuspectedComponent sc : comps) {
            JPanel card = new JPanel(new BorderLayout(4, 2));
            card.setBackground(new Color(248, 250, 253));
            card.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(new Color(215, 225, 238), 1),
                    new EmptyBorder(5, 8, 5, 8)
            ));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));

            JLabel title = new JLabel(sc.getComponentName() + "  (" + (int)(sc.getProbability() * 100) + "% confidence)");
            title.setFont(new Font("Segoe UI", Font.BOLD, 12));
            card.add(title, BorderLayout.NORTH);

            JLabel reason = new JLabel("<html><body style='width:240px;'>" + sc.getReason() + "</body></html>");
            reason.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            reason.setForeground(new Color(90, 100, 115));
            card.add(reason, BorderLayout.CENTER);

            geminiComponentsListPanel.add(card);
            geminiComponentsListPanel.add(Box.createVerticalStrut(4));
        }
        geminiComponentsListPanel.revalidate();
        geminiComponentsListPanel.repaint();
    }

    private void forwardSelectedToTriage() {
        int row = errorsTable.getSelectedRow();
        if (row >= 0 && row < capturedErrors.size()) {
            ErrorRecord rec = capturedErrors.get(row);
            String targetApp = appNameField != null && !appNameField.getText().trim().isEmpty()
                    ? appNameField.getText().trim()
                    : rec.getFileName();

            sourceModuleField.setText(targetApp);
            stackTraceArea.setText(rec.getRawMessage());

            StringBuilder logInfo = new StringBuilder();
            logInfo.append("Source: ").append(rec.getFileName());
            if (rec.isRecurring()) {
                logInfo.append(" [RECURRING x").append(rec.getFrequencyCount()).append("]");
            }
            if (rec.getNormalizedSignature() != null && !rec.getNormalizedSignature().isBlank()) {
                logInfo.append("\nNormalized Signature: ").append(rec.getNormalizedSignature());
            }
            if (geminiExplanationArea != null && !geminiExplanationArea.getText().isBlank()) {
                logInfo.append("\nGemini Diagnostics: ").append(geminiExplanationArea.getText().replace('\n', ' '));
            }
            systemLogsArea.setText(logInfo.toString());
            tabbedPane.setSelectedIndex(1);
        }
    }

    // =========================================================================
    // Tab 2: Incident Triage & Diagnostics + Dispatch Summary
    // =========================================================================
    private JPanel createIncidentTriageTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(10, 10, 10, 10));

        // Top: Context configuration & Run Diagnostics button
        JPanel contextCard = new JPanel(new BorderLayout(8, 8));
        contextCard.setBorder(new TitledBorder("Diagnostic Context & Trigger"));

        JPanel fieldsGrid = new JPanel(new GridLayout(1, 3, 8, 8));

        // Module
        JPanel modPanel = new JPanel(new BorderLayout(4, 4));
        modPanel.add(new JLabel("Source Module:"), BorderLayout.NORTH);
        sourceModuleField = new JTextField("AuthFilterService");
        sourceModuleField.setFont(new Font("Consolas", Font.PLAIN, 12));
        modPanel.add(sourceModuleField, BorderLayout.CENTER);
        fieldsGrid.add(modPanel);

        // Stack Trace
        JPanel stPanel = new JPanel(new BorderLayout(4, 4));
        stPanel.add(new JLabel("Exception / Stack Trace:"), BorderLayout.NORTH);
        stackTraceArea = new JTextArea(3, 20);
        stackTraceArea.setFont(new Font("Consolas", Font.PLAIN, 11));
        stackTraceArea.setText("java.lang.NullPointerException: Token verification failed at line 42");
        stPanel.add(new JScrollPane(stackTraceArea), BorderLayout.CENTER);
        fieldsGrid.add(stPanel);

        // Recent Logs
        JPanel logPanel = new JPanel(new BorderLayout(4, 4));
        logPanel.add(new JLabel("Recent System Logs:"), BorderLayout.NORTH);
        systemLogsArea = new JTextArea(3, 20);
        systemLogsArea.setFont(new Font("Consolas", Font.PLAIN, 11));
        systemLogsArea.setText("HikariPool-1: Connection pool exhausted. Lock wait timeout in DB.");
        logPanel.add(new JScrollPane(systemLogsArea), BorderLayout.CENTER);
        fieldsGrid.add(logPanel);

        contextCard.add(fieldsGrid, BorderLayout.CENTER);

        // Prominent Run Diagnostics Button
        JPanel actionRow = new JPanel(new BorderLayout(8, 8));
        actionRow.setBorder(new EmptyBorder(6, 0, 0, 0));

        runDiagnosticsBtn = new JButton("▶ Run Diagnostics");
        runDiagnosticsBtn.setFont(new Font("Segoe UI", Font.BOLD, 15));
        runDiagnosticsBtn.setBackground(new Color(24, 134, 75));
        runDiagnosticsBtn.setForeground(Color.WHITE);
        runDiagnosticsBtn.setFocusPainted(false);
        runDiagnosticsBtn.setPreferredSize(new Dimension(220, 42));
        runDiagnosticsBtn.addActionListener(e -> executeDiagnostics());

        progressBar = new JProgressBar();
        progressBar.setIndeterminate(false);
        progressBar.setStringPainted(true);
        progressBar.setString("Ready");

        actionRow.add(runDiagnosticsBtn, BorderLayout.WEST);
        actionRow.add(progressBar, BorderLayout.CENTER);
        contextCard.add(actionRow, BorderLayout.SOUTH);

        // Center Split: Top is Live Status Logs, Bottom is Split of Incident History & Dispatch Summary Card
        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        verticalSplit.setResizeWeight(0.35);

        // Live Status Logs
        JPanel liveLogPanel = new JPanel(new BorderLayout(4, 4));
        liveLogPanel.setBorder(new TitledBorder("Live Orchestration Status Logs"));
        liveStatusArea = new JTextArea();
        liveStatusArea.setEditable(false);
        liveStatusArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        liveStatusArea.setBackground(new Color(20, 24, 33));
        liveStatusArea.setForeground(new Color(220, 230, 242));
        liveStatusArea.setText("[SYSTEM] Orchestrator standby. Click 'Run Diagnostics' to execute workflow.\n");
        liveLogPanel.add(new JScrollPane(liveStatusArea), BorderLayout.CENTER);

        // Bottom horizontal split: Left is History Table, Right is Dispatched Summary Card
        JSplitPane bottomSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        bottomSplit.setResizeWeight(0.55);

        // Incident History Table
        JPanel historyPanel = new JPanel(new BorderLayout(4, 4));
        historyPanel.setBorder(new TitledBorder("Triggered Incident History"));

        String[] histCols = {"ID", "Time", "Severity", "Summary & Recurrence", "Suspected Components", "Recipients", "Triage URL"};
        historyTableModel = new DefaultTableModel(histCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        historyTable = new JTable(historyTableModel);
        historyTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        historyTable.setRowHeight(24);

        // Custom severity badge renderer
        historyTable.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSel, hasFocus, r, c);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
                int sev = 0;
                try { sev = Integer.parseInt(value.toString()); } catch (Exception ignored) {}
                if (!isSel) {
                    switch (sev) {
                        case 1 -> { lbl.setBackground(new Color(40, 167, 69)); lbl.setForeground(Color.WHITE); }
                        case 2 -> { lbl.setBackground(new Color(133, 196, 76)); lbl.setForeground(Color.WHITE); }
                        case 3 -> { lbl.setBackground(new Color(253, 126, 20)); lbl.setForeground(Color.WHITE); }
                        case 4 -> { lbl.setBackground(new Color(232, 89, 44)); lbl.setForeground(Color.WHITE); }
                        case 5 -> { lbl.setBackground(new Color(220, 53, 69)); lbl.setForeground(Color.WHITE); }
                        default -> { lbl.setBackground(Color.LIGHT_GRAY); lbl.setForeground(Color.BLACK); }
                    }
                    lbl.setOpaque(true);
                }
                return lbl;
            }
        });

        historyTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = historyTable.getSelectedRow();
                if (row >= 0 && row < incidentHistory.size()) {
                    renderDispatchSummaryCard(incidentHistory.get(row));
                }
            }
        });

        // Double-click table row to open triage URL in browser
        historyTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    openSelectedTriageUrl();
                }
            }
        });

        historyPanel.add(new JScrollPane(historyTable), BorderLayout.CENTER);

        JPanel historyBottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        openBrowserBtn = new JButton("🌐 Open Selected Triage Webpage");
        openBrowserBtn.addActionListener(e -> openSelectedTriageUrl());
        historyBottom.add(openBrowserBtn);
        historyPanel.add(historyBottom, BorderLayout.SOUTH);

        // Right/Side: Triage Dispatch Summary Card Panel
        JPanel dispatchPanel = createDispatchSummaryPanel();

        bottomSplit.setLeftComponent(historyPanel);
        bottomSplit.setRightComponent(dispatchPanel);

        verticalSplit.setTopComponent(liveLogPanel);
        verticalSplit.setBottomComponent(bottomSplit);

        panel.add(contextCard, BorderLayout.NORTH);
        panel.add(verticalSplit, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createDispatchSummaryPanel() {
        dispatchSummaryCard = new JPanel(new BorderLayout(6, 6));
        dispatchSummaryCard.setBorder(new TitledBorder("Triage Dispatch & Notification Summary"));
        dispatchSummaryCard.setBackground(Color.WHITE);

        // Header
        JPanel cardHeader = new JPanel(new BorderLayout(4, 4));
        cardHeader.setBackground(Color.WHITE);
        cardHeader.setBorder(new EmptyBorder(8, 8, 4, 8));

        summaryCardTitle = new JLabel("Standby: Ready to Dispatch Incident Alerts");
        summaryCardTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));

        summaryCardStatusBadge = new JLabel("NO ACTIVE DISPATCH");
        summaryCardStatusBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        summaryCardStatusBadge.setForeground(new Color(120, 130, 140));

        cardHeader.add(summaryCardTitle, BorderLayout.CENTER);
        cardHeader.add(summaryCardStatusBadge, BorderLayout.EAST);
        dispatchSummaryCard.add(cardHeader, BorderLayout.NORTH);

        // Center: Recipients container
        summaryCardRecipientsList = new JPanel();
        summaryCardRecipientsList.setLayout(new BoxLayout(summaryCardRecipientsList, BoxLayout.Y_AXIS));
        summaryCardRecipientsList.setBackground(new Color(250, 252, 255));
        summaryCardRecipientsList.setBorder(new EmptyBorder(10, 10, 10, 10));

        JLabel placeholderLabel = new JLabel("<html><i>Run diagnostics to trigger the triage pipeline.<br>A summary card showing successfully notified on-call developers will be rendered here.</i></html>");
        placeholderLabel.setForeground(new Color(110, 120, 135));
        summaryCardRecipientsList.add(placeholderLabel);

        JScrollPane scrollRecipients = new JScrollPane(summaryCardRecipientsList);
        scrollRecipients.setBorder(new LineBorder(new Color(230, 235, 245), 1));
        dispatchSummaryCard.add(scrollRecipients, BorderLayout.CENTER);

        // Bottom Actions
        JPanel cardFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        cardFooter.setBackground(Color.WHITE);

        summaryCardViewDevsBtn = new JButton("👥 View On-Call Directory");
        summaryCardViewDevsBtn.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        summaryCardViewDevsBtn.addActionListener(e -> tabbedPane.setSelectedIndex(2));

        summaryCardOpenWebBtn = new JButton("🌐 Open Triage Page");
        summaryCardOpenWebBtn.setFont(new Font("Segoe UI", Font.BOLD, 11));
        summaryCardOpenWebBtn.setEnabled(false);
        summaryCardOpenWebBtn.addActionListener(e -> openSelectedTriageUrl());

        cardFooter.add(summaryCardViewDevsBtn);
        cardFooter.add(summaryCardOpenWebBtn);
        dispatchSummaryCard.add(cardFooter, BorderLayout.SOUTH);

        return dispatchSummaryCard;
    }

    private void renderDispatchSummaryCard(IncidentOrchestrator.OrchestrationResult result) {
        if (result == null) return;

        IncidentReport report = result.incidentReport();
        List<Developer> notifiedDevs = result.eligibleDevelopers();

        summaryCardTitle.setText("Incident " + report.getId() + " - Severity " + result.severityLevel() + "/5");

        if (result.emailDispatched() && !notifiedDevs.isEmpty()) {
            summaryCardStatusBadge.setText("✓ " + notifiedDevs.size() + " DEVELOPERS NOTIFIED");
            summaryCardStatusBadge.setForeground(new Color(24, 134, 75));
        } else if (notifiedDevs.isEmpty()) {
            summaryCardStatusBadge.setText("⚠ NO ON-CALL MATCH");
            summaryCardStatusBadge.setForeground(new Color(220, 120, 20));
        } else {
            summaryCardStatusBadge.setText("⚠ DISPATCH FAILED");
            summaryCardStatusBadge.setForeground(new Color(210, 45, 45));
        }

        summaryCardRecipientsList.removeAll();

        // Notification Overview Banner
        JPanel banner = new JPanel(new BorderLayout(6, 4));
        banner.setBackground(new Color(235, 248, 240));
        banner.setBorder(new CompoundBorder(new LineBorder(new Color(180, 225, 195), 1), new EmptyBorder(6, 8, 6, 8)));

        JLabel bannerTitle = new JLabel("<html><b>Email Dispatch Succeeded via SMTP</b><br>"
                + "<small>Triage URL: " + result.triageUrl() + "</small></html>");
        bannerTitle.setForeground(new Color(20, 100, 50));
        banner.add(bannerTitle, BorderLayout.CENTER);
        summaryCardRecipientsList.add(banner);
        summaryCardRecipientsList.add(Box.createVerticalStrut(8));

        // Subheader
        JLabel devHeader = new JLabel("Notified On-Call Engineers (" + notifiedDevs.size() + "):");
        devHeader.setFont(new Font("Segoe UI", Font.BOLD, 12));
        summaryCardRecipientsList.add(devHeader);
        summaryCardRecipientsList.add(Box.createVerticalStrut(4));

        if (notifiedDevs.isEmpty()) {
            JLabel emptyLbl = new JLabel("<html><i>No active developers in database matched seniority threshold &ge; "
                    + result.severityLevel() + ".</i></html>");
            emptyLbl.setForeground(new Color(120, 130, 140));
            summaryCardRecipientsList.add(emptyLbl);
        } else {
            for (Developer dev : notifiedDevs) {
                JPanel devRow = new JPanel(new BorderLayout(8, 2));
                devRow.setBackground(Color.WHITE);
                devRow.setBorder(new CompoundBorder(new LineBorder(new Color(225, 230, 240), 1), new EmptyBorder(6, 8, 6, 8)));

                JLabel nameLbl = new JLabel("<html><b>" + dev.getName() + "</b> (Seniority Level " + dev.getSeniorityLevel() + ")<br>"
                        + "<span style='color:#555'>" + dev.getEmail() + "</span></html>");
                nameLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));

                JLabel statusBadge = new JLabel("● SENT");
                statusBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
                statusBadge.setForeground(new Color(24, 134, 75));

                devRow.add(nameLbl, BorderLayout.CENTER);
                devRow.add(statusBadge, BorderLayout.EAST);

                summaryCardRecipientsList.add(devRow);
                summaryCardRecipientsList.add(Box.createVerticalStrut(4));
            }
        }

        summaryCardOpenWebBtn.setEnabled(true);
        summaryCardRecipientsList.revalidate();
        summaryCardRecipientsList.repaint();
    }

    private void executeDiagnostics() {
        runDiagnosticsBtn.setEnabled(false);
        progressBar.setIndeterminate(true);
        progressBar.setString("Running 5-Step Pipeline...");
        liveStatusArea.setText("");

        String module = sourceModuleField.getText().trim();
        String stackTrace = stackTraceArea.getText().trim();
        String logs = systemLogsArea.getText().trim();

        // Compute normalized signature
        String rawToSign = !stackTrace.isBlank() ? stackTrace : logs;
        String normalizedSignature = LogParser.generateNormalizedSignature(rawToSign);

        DiagnosticContext ctx = new DiagnosticContext(
                Instant.now(),
                module,
                stackTrace,
                logs,
                false,
                1,
                normalizedSignature
        );

        // Worker thread executes in background so the Swing UI never freezes
        SwingWorker<IncidentOrchestrator.OrchestrationResult, String> worker =
                new SwingWorker<>() {
                    @Override
                    protected IncidentOrchestrator.OrchestrationResult doInBackground() {
                        return orchestrator.runDiagnostics(ctx, (step, msg) -> publish("[" + step + "] " + msg));
                    }

                    @Override
                    protected void process(List<String> chunks) {
                        for (String line : chunks) {
                            liveStatusArea.append(line + "\n");
                            liveStatusArea.setCaretPosition(liveStatusArea.getDocument().getLength());
                        }
                    }

                    @Override
                    protected void done() {
                        try {
                            IncidentOrchestrator.OrchestrationResult result = get();
                            incidentHistory.add(result);
                            addHistoryRow(result);

                            // Explicitly render summary card of notified developers
                            renderDispatchSummaryCard(result);

                            // Refresh on-call tab to reflect new notification entries in DB
                            refreshDevelopersAndNotifications();

                            progressBar.setIndeterminate(false);
                            progressBar.setValue(100);
                            String statusStr = "Completed - Severity " + result.severityLevel();
                            if (result.incidentReport().isRecurring()) {
                                statusStr += " [RECURRING x" + result.incidentReport().getOccurrenceCount() + "]";
                            }
                            progressBar.setString(statusStr);
                        } catch (Exception ex) {
                            liveStatusArea.append("[ERROR] Pipeline failure: " + ex.getMessage() + "\n");
                            progressBar.setIndeterminate(false);
                            progressBar.setString("Failed");
                        } finally {
                            runDiagnosticsBtn.setEnabled(true);
                        }
                    }
                };

        worker.execute();
    }

    private void addHistoryRow(IncidentOrchestrator.OrchestrationResult res) {
        IncidentReport rep = res.incidentReport();
        String timeStr = LocalDateTime.now().format(TIME_FMT);
        StringBuilder comps = new StringBuilder();
        if (rep.getComponents() != null) {
            for (SuspectedComponent c : rep.getComponents()) {
                if (!comps.isEmpty()) comps.append(", ");
                comps.append(c.getName()).append(" (").append((int)(c.getProbability() * 100)).append("%)");
            }
        }
        String summaryDisplay = rep.isRecurring()
                ? "⚠️ [RECURRING x" + rep.getOccurrenceCount() + "] " + rep.getSummary()
                : rep.getSummary();

        historyTableModel.addRow(new Object[]{
                rep.getId(),
                timeStr,
                res.severityLevel(),
                summaryDisplay,
                comps.toString(),
                res.eligibleDevelopers().size() + " Devs",
                res.triageUrl()
        });
        int lastRow = historyTable.getRowCount() - 1;
        historyTable.setRowSelectionInterval(lastRow, lastRow);
    }

    private void openSelectedTriageUrl() {
        int row = historyTable.getSelectedRow();
        if (row < 0 || row >= incidentHistory.size()) {
            JOptionPane.showMessageDialog(this, "Please select an incident row first.", "Notice", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        IncidentOrchestrator.OrchestrationResult res = incidentHistory.get(row);
        String url = res.triageUrl();
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                JOptionPane.showMessageDialog(this, "Cannot open browser automatically. Link:\n" + url, "Triage URL", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Failed to open browser: " + e.getMessage() + "\nURL: " + url, "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // =========================================================================
    // Tab 3: On-Call Developers & Notification History
    // =========================================================================
    private JPanel createDevelopersTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(10, 10, 10, 10));

        // Top Toolbar
        JPanel topBar = new JPanel(new BorderLayout(8, 6));
        topBar.setBorder(new TitledBorder("On-Call Developer Directory & Alert Audit"));

        devStatsLabel = new JLabel("Loading on-call developers from MySQL database...");
        devStatsLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        devStatsLabel.setForeground(new Color(40, 50, 70));

        JPanel topActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        refreshDevsBtn = new JButton("🔄 Refresh From Database");
        refreshDevsBtn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        refreshDevsBtn.addActionListener(e -> refreshDevelopersAndNotifications());
        topActions.add(refreshDevsBtn);

        topBar.add(devStatsLabel, BorderLayout.CENTER);
        topBar.add(topActions, BorderLayout.EAST);
        panel.add(topBar, BorderLayout.NORTH);

        // Center Split: Left is Developer Roster, Right is Email Notification History
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        splitPane.setResizeWeight(0.50);

        // Left: Developers Table
        JPanel devTablePanel = new JPanel(new BorderLayout(4, 4));
        devTablePanel.setBorder(new TitledBorder("On-Call Developer Roster (Database: developers)"));

        String[] devCols = {"ID", "Status", "Developer Name", "Email Address", "Seniority"};
        developersTableModel = new DefaultTableModel(devCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        developersTable = new JTable(developersTableModel);
        developersTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        developersTable.setRowHeight(26);
        developersTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        // Status Renderer: Pill badge showing active/inactive
        developersTable.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSel, hasFocus, r, c);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
                boolean active = "● ACTIVE".equalsIgnoreCase(String.valueOf(value)) || "ACTIVE".equalsIgnoreCase(String.valueOf(value));
                if (!isSel) {
                    if (active) {
                        lbl.setBackground(new Color(220, 245, 225));
                        lbl.setForeground(new Color(25, 135, 60));
                    } else {
                        lbl.setBackground(new Color(240, 240, 240));
                        lbl.setForeground(new Color(110, 115, 125));
                    }
                    lbl.setOpaque(true);
                }
                return lbl;
            }
        });

        // Seniority Level Renderer
        developersTable.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSel, hasFocus, r, c);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
                return lbl;
            }
        });

        // Clicking a developer filters their notification history
        developersTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int row = developersTable.getSelectedRow();
                filterNotificationsBySelectedDeveloper(row);
            }
        });

        devTablePanel.add(new JScrollPane(developersTable), BorderLayout.CENTER);

        // Right: Notification History Table
        JPanel notifTablePanel = new JPanel(new BorderLayout(4, 4));
        notifTablePanel.setBorder(new TitledBorder("Sent Email Notification History (Database: incident_notifications)"));

        String[] notifCols = {"Log ID", "Notified At", "Incident ID", "Recipient Name", "Recipient Email", "Status"};
        notificationHistoryTableModel = new DefaultTableModel(notifCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        notificationHistoryTable = new JTable(notificationHistoryTableModel);
        notificationHistoryTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        notificationHistoryTable.setRowHeight(24);

        // Delivery Status badge renderer
        notificationHistoryTable.getColumnModel().getColumn(5).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSel, boolean hasFocus, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSel, hasFocus, r, c);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
                String status = String.valueOf(value);
                if (!isSel) {
                    if ("SENT".equalsIgnoreCase(status)) {
                        lbl.setBackground(new Color(220, 245, 225));
                        lbl.setForeground(new Color(25, 135, 60));
                    } else {
                        lbl.setBackground(new Color(255, 230, 230));
                        lbl.setForeground(new Color(190, 40, 40));
                    }
                    lbl.setOpaque(true);
                }
                return lbl;
            }
        });

        notifTablePanel.add(new JScrollPane(notificationHistoryTable), BorderLayout.CENTER);

        JPanel notifBottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
        notifFilterLabel = new JLabel("Showing all notification history. Select a developer on the left to filter.");
        notifFilterLabel.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        notifFilterLabel.setForeground(new Color(90, 100, 115));
        notifBottom.add(notifFilterLabel);
        notifTablePanel.add(notifBottom, BorderLayout.SOUTH);

        splitPane.setLeftComponent(devTablePanel);
        splitPane.setRightComponent(notifTablePanel);

        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    private void refreshDevelopersAndNotifications() {
        if (refreshDevsBtn != null) {
            refreshDevsBtn.setEnabled(false);
        }
        if (devStatsLabel != null) {
            devStatsLabel.setText("Querying MySQL database for developer roster and notification logs...");
        }

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            private List<Developer> devs;
            private List<IncidentNotificationDao.NotificationRecord> notifs;

            @Override
            protected Void doInBackground() {
                devs = developerRepository.findAllDevelopers();
                notifs = incidentNotificationDao.getNotificationHistory();
                return null;
            }

            @Override
            protected void done() {
                if (refreshDevsBtn != null) {
                    refreshDevsBtn.setEnabled(true);
                }
                cachedDevelopers.clear();
                cachedDevelopers.addAll(devs);

                cachedNotifications.clear();
                cachedNotifications.addAll(notifs);

                // Update Developers Table
                if (developersTableModel != null) {
                    developersTableModel.setRowCount(0);
                    int activeCount = 0;
                    for (Developer d : devs) {
                        if (d.isActive()) activeCount++;
                        developersTableModel.addRow(new Object[]{
                                d.getId(),
                                d.isActive() ? "● ACTIVE" : "○ INACTIVE",
                                d.getName(),
                                d.getEmail(),
                                "Level " + d.getSeniorityLevel()
                        });
                    }
                    if (devStatsLabel != null) {
                        devStatsLabel.setText(String.format("On-Call Roster: %d Active / %d Total Engineers | Total Alert Notifications Dispatched: %d",
                                activeCount, devs.size(), notifs.size()));
                    }
                }

                // Update Notifications Table
                populateNotificationsTable(cachedNotifications);
            }
        };
        worker.execute();
    }

    private void populateNotificationsTable(List<IncidentNotificationDao.NotificationRecord> records) {
        if (notificationHistoryTableModel == null) return;
        notificationHistoryTableModel.setRowCount(0);
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (IncidentNotificationDao.NotificationRecord n : records) {
            String timeStr = n.notifiedAt() != null ? n.notifiedAt().toLocalDateTime().format(dtf) : "N/A";
            notificationHistoryTableModel.addRow(new Object[]{
                    n.id(),
                    timeStr,
                    "inc-" + n.incidentId(),
                    n.developerName(),
                    n.developerEmail(),
                    n.deliveryStatus()
            });
        }
    }

    private void filterNotificationsBySelectedDeveloper(int row) {
        if (row < 0 || row >= cachedDevelopers.size()) {
            populateNotificationsTable(cachedNotifications);
            if (notifFilterLabel != null) {
                notifFilterLabel.setText("Showing all notification history (" + cachedNotifications.size() + " total).");
            }
            return;
        }

        Developer dev = cachedDevelopers.get(row);
        List<IncidentNotificationDao.NotificationRecord> filtered = new ArrayList<>();
        for (IncidentNotificationDao.NotificationRecord n : cachedNotifications) {
            if (n.developerId() == dev.getId() || dev.getEmail().equalsIgnoreCase(n.developerEmail())) {
                filtered.add(n);
            }
        }
        populateNotificationsTable(filtered);
        if (notifFilterLabel != null) {
            notifFilterLabel.setText(String.format("Showing %d email notifications sent to %s (%s). Click blank space to reset.",
                    filtered.size(), dev.getName(), dev.getEmail()));
        }
    }

    /**
     * Programmatic entry point to display the desktop dashboard.
     */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            DesktopDashboard dashboard = new DesktopDashboard();
            dashboard.setVisible(true);
        });
    }
}
