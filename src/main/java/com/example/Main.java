package com.example;

import com.example.util.ServiceStarter;
import java.util.logging.Logger;

/**
 * Application entry point. Ensures required services are up before proceeding.
 */
public class Main {
    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {
        LOG.info("Application starting...");
        ServiceStarter.Result result = ServiceStarter.ensureServices();
        // Show any service start failures in a non‑blocking dialog but continue.
        if (!result.allOk()) {
            StringBuilder sb = new StringBuilder("The following required services failed to start:\n");
            result.errors.forEach(e -> sb.append("- ").append(e).append('\n'));
            // Use Swing to present the message; this runs on the EDT.
            javax.swing.SwingUtilities.invokeLater(() -> {
                javax.swing.JOptionPane.showMessageDialog(
                        null,
                        sb.toString(),
                        "Service Start Errors",
                        javax.swing.JOptionPane.ERROR_MESSAGE);
            });
        }
        // Start embedded incident triage web server – it now falls back to an ephemeral port if 8080 is busy.
        com.example.util.IncidentWebServer webServer = com.example.util.IncidentWebServer.create();
        webServer.start();

        // Launch desktop dashboard GUI if graphics environment is supported.
        System.setProperty("java.awt.headless", "false");
        System.out.println("Headless: " + java.awt.GraphicsEnvironment.isHeadless());
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            javax.swing.SwingUtilities.invokeLater(() -> {
                try {
                    com.example.ui.DesktopDashboard dashboard = new com.example.ui.DesktopDashboard(
                            new com.example.diagnostics.IncidentOrchestrator(
                                    new com.example.diagnostics.LlmSeverityClassifier(),
                                    new com.example.database.DeveloperRepository(),
                                    webServer,
                                    new com.example.util.EmailNotificationService()
                            )
                    );
                    // When window is closed, release latch so main can exit gracefully.
                    dashboard.addWindowListener(new java.awt.event.WindowAdapter() {
                        @Override
                        public void windowClosed(java.awt.event.WindowEvent e) {
                            latch.countDown();
                        }
                    });
                    dashboard.setVisible(true);
                    // Force the window to the front and ensure it is not minimized
                    dashboard.setAlwaysOnTop(true);
                    dashboard.toFront();
                    dashboard.requestFocus();
                    LOG.info("DesktopDashboard UI displayed. Bounds=" + dashboard.getBounds());
                } catch (Exception e) {
                    LOG.log(java.util.logging.Level.SEVERE, "Failed to launch DesktopDashboard UI", e);
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        javax.swing.JOptionPane.showMessageDialog(
                                null,
                                "Failed to start the GUI: " + e.getMessage(),
                                "Critical Error",
                                javax.swing.JOptionPane.ERROR_MESSAGE);
                    });
                }
            });
            try {
                latch.await();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
    }

}
