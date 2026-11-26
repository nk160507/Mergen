package com.example.build;

import com.example.parser.ErrorParser;
import com.example.parser.ErrorRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages the execution of an external build/compile command and watches its standard error stream.
 * <p>
 *   The class spawns the process in a dedicated background thread, reads {@code stderr}
 *   line‑by‑line, parses each line with {@link ErrorParser}, and forwards successful
 *   {@link ErrorRecord} instances to the supplied {@link OnErrorCapturedListener}.
 * </p>
 * Thread‑safety is achieved by synchronising access to the mutable fields that control the
 * process lifecycle.
 */
public class BuildProcessManager {
    private static final Logger LOGGER = Logger.getLogger(BuildProcessManager.class.getName());

    private final List<String> command;
    private final Path workingDirectory;
    private final OnErrorCapturedListener listener;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Process process;
    private Future<?> runningTask;

    /**
     * Creates a new manager.
     *
     * @param command          command and arguments to execute (e.g. {@code ["javac", "My.java"]})
     * @param workingDirectory directory from which the command should be launched
     * @param listener         callback that receives parsed {@link ErrorRecord}s
     */
    public BuildProcessManager(List<String> command, Path workingDirectory, OnErrorCapturedListener listener) {
        this.command = Objects.requireNonNull(command, "command must not be null");
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory must not be null");
        this.listener = Objects.requireNonNull(listener, "listener must not be null");
    }

    /** Starts the external process and begins watching its error stream. */
    public synchronized void start() {
        if (runningTask != null && !runningTask.isDone()) {
            throw new IllegalStateException("Process is already running");
        }
        runningTask = executor.submit(this::runProcess);
    }

    /** Attempts to stop the running process and shuts down the background thread. */
    public synchronized void stop() {
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (runningTask != null) {
            runningTask.cancel(true);
        }
        executor.shutdownNow();
    }

    private void runProcess() {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workingDirectory.toFile());
        pb.redirectErrorStream(false); // keep stderr separate
        try {
            process = pb.start();
            try (BufferedReader errReader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                String line;
                while ((line = errReader.readLine()) != null && !Thread.currentThread().isInterrupted()) {
                    // Parse each line; if parsing fails we get an "unknown" record – ignore those.
                    ErrorRecord record = ErrorParser.parse(line);
                    if (!"unknown".equals(record.getFileName())) {
                        try {
                            listener.onErrorCaptured(record);
                        } catch (Exception ex) {
                            LOGGER.log(Level.WARNING, "Listener threw an exception while handling ErrorRecord", ex);
                        }
                    }
                }
            }
            // Wait for the process to finish so resources are cleaned up.
            int exitCode = process.waitFor();
            LOGGER.info(() -> "Build process exited with code " + exitCode);
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to start build process", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.log(Level.INFO, "Build process watcher thread was interrupted", e);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
