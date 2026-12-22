package dev.ember3d.editor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Runs the repository's Gradle wrapper on a thread of its own, one build at a time (F3-102). */
final class GradleRunner {

    private static final int LINES = 2000;

    private final Path repo;
    private final List<String> lines = new ArrayList<>();
    private Process process;
    private Boolean result;   // set by the thread, taken by poll()
    private boolean running;

    GradleRunner(Path repo) {
        this.repo = repo;
    }

    /** Starts a build; its lines replace the last ones'. */
    synchronized void start(String... arguments) {
        if (running) {
            throw new IllegalStateException("A build is running already");
        }
        running = true;
        result = null;
        lines.clear();
        lines.add("> gradlew " + String.join(" ", arguments));
        Thread thread = new Thread(() -> run(arguments), "editor-gradle");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(String... arguments) {
        boolean ok = false;
        try {
            boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
            List<String> command = new ArrayList<>();
            command.add(repo.resolve(windows ? "gradlew.bat" : "gradlew").toString());
            command.add("--console=plain");
            command.add("-q");
            command.addAll(List.of(arguments));
            ProcessBuilder builder = new ProcessBuilder(command).directory(repo.toFile()).redirectErrorStream(true);
            builder.environment().putIfAbsent("JAVA_HOME", System.getProperty("java.home"));
            Process p = builder.start();
            synchronized (this) {
                process = p;
            }
            p.getOutputStream().close();
            try (BufferedReader out = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line = out.readLine(); line != null; line = out.readLine()) {
                    add(line);
                }
            }
            ok = p.waitFor() == 0;
        } catch (IOException e) {
            add("Gradle cannot be started: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (this) {
            lines.add(ok ? "Done" : "FAILED");
            process = null;
            running = false;
            result = ok;
        }
    }

    private synchronized void add(String line) {
        if (lines.size() < LINES) {
            lines.add(line);
        }
    }

    synchronized boolean isRunning() {
        return running;
    }

    /** Once after each build whether it went well; else null. */
    synchronized Boolean poll() {
        Boolean out = result;
        result = null;
        return out;
    }

    /** A copy of what the build has written. */
    synchronized List<String> lines() {
        return new ArrayList<>(lines);
    }

    /** Stops the build this runner started, if one is running. */
    synchronized void stop() {
        if (process != null) {
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
        }
    }
}
