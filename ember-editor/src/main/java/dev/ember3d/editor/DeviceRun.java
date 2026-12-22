package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.LogLevel;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One run of a project on a device (F3-108): after the build, installs the debug app over the old one, starts it and
 * brings its log here until it ends. Works on a thread of its own; a step that fails ends the run.
 */
final class DeviceRun {

    enum Step {
        BUILD("Build"), INSTALL("Install"), START("Start"), RUNNING("Running"), ENDED("Ended");

        final String words;

        Step(String words) {
            this.words = words;
        }
    }

    /** What the build has made. */
    record App(String id, Path apk) {
    }

    private static final int INSTALL_SECONDS = 300;
    private static final int LOOK_MILLIS = 1500;
    private static final Pattern MAP_ID = Pattern.compile("[A-Za-z0-9._-]+");
    private static final Pattern LOG_LINE = Pattern.compile("([VDIWEFA])/(.*?)\\s*: (.*)");
    private static final String WARNS = "[WARN] ";   // libGDX has no such level: the engine writes it in the text
    private static final Pattern OWN_TAG = Pattern.compile("[a-z][a-z0-9_-]*");

    private final Adb adb;
    private final Device device;
    private final Path android;
    private final String map;
    private final LogLines log;
    private volatile Step step = Step.BUILD;
    private volatile String error;
    private volatile App app;
    private volatile Process logcat;
    private Thread thread;

    /**
     * @param android the folder of the project's Android app
     * @param map the map to start with, or null for the whole game
     */
    DeviceRun(Adb adb, Device device, Path android, String map, LogLines log) {
        this.adb = adb;
        this.device = device;
        this.android = android;
        this.map = map;
        this.log = log;
    }

    Device device() {
        return device;
    }

    String map() {
        return map;
    }

    Step step() {
        return step;
    }

    /** Why the step failed, or null. */
    String error() {
        return error;
    }

    /** On the way to the device: it can be cancelled. */
    boolean isBusy() {
        return error == null && step.compareTo(Step.RUNNING) < 0;
    }

    boolean isRunning() {
        return error == null && step == Step.RUNNING;
    }

    void fail(String why) {
        if (error == null) {
            error = why;
            log.write(LogLevel.ERROR, device.name(), step.words + ": " + why, null);
        }
    }

    /** The build has ended. */
    synchronized void built(boolean ok) {
        if (error != null) {
            return;   // cancelled
        }
        if (!ok) {
            fail("The build failed; its lines are below");
            return;
        }
        thread = new Thread(this::work, "editor-device");
        thread.setDaemon(true);
        thread.start();
    }

    /** Ends the way to the device, or only the listening when the app runs there. */
    synchronized void cancel() {
        if (isBusy()) {
            fail("Cancelled");
        }
        if (thread != null) {
            thread.interrupt();
        }
        Process listening = logcat;
        if (listening != null) {
            listening.destroy();
        }
    }

    /** Ends the app on the device; the run notices that. */
    void stopApp() {
        App running = app;
        if (running != null) {
            Thread stopping = new Thread(() -> {
                try {
                    adb.shell(device, "am", "force-stop", running.id());
                } catch (IOException e) {
                    log.write(LogLevel.WARN, device.name(), "The app was not stopped: " + e.getMessage(), null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "editor-device-stop");
            stopping.setDaemon(true);
            stopping.start();
        }
    }

    private void work() {
        try {
            app = read(android.resolve("build/outputs/apk/debug"));
            step = Step.INSTALL;
            Adb.Result installed = adb.run(INSTALL_SECONDS, "-s", device.serial(), "install", "-r", "-t",
                    app.apk().toString());
            if (installed.code() != 0 || !installed.out().contains("Success")) {
                fail(Adb.explain(installed.out()));
                return;
            }
            step = Step.START;
            start();
        } catch (IOException e) {
            fail(e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // cancelled
        } finally {
            Process listening = logcat;
            if (listening != null) {
                listening.destroy();
            }
        }
    }

    private void start() throws IOException, InterruptedException {
        String found = adb.shell(device, "cmd", "package", "resolve-activity", "--brief", "-a",
                "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", app.id()).out();
        String activity = found.substring(found.lastIndexOf('\n') + 1).strip();
        if (!activity.startsWith(app.id() + "/")) {
            fail("The app has no activity to start: " + Adb.explain(found));
            return;
        }
        Adb.Result started = map == null ? adb.shell(device, "am", "start", "-S", "-W", "-n", activity)
                : adb.shell(device, "am", "start", "-S", "-W", "-n", activity, "--es", "ember.map", mapId(map));
        if (started.code() != 0 || started.out().contains("Error")) {
            fail(Adb.explain(started.out()));
            return;
        }
        String process = process();
        if (process.isEmpty()) {
            fail("The app ended at once; adb logcat says more");
            return;
        }
        listen(process);
        step = Step.RUNNING;
        log.write(LogLevel.INFO, device.name(), "Playing " + (map == null ? app.id() : map), null);
        while (process().equals(process)) {
            Thread.sleep(LOOK_MILLIS);
        }
        step = Step.ENDED;
        log.write(LogLevel.INFO, device.name(), "The app has ended", null);
    }

    /** The words go through the device's shell, so an ID with other characters is refused. */
    static String mapId(String map) throws IOException {
        if (!MAP_ID.matcher(map).matches()) {
            throw new IOException("\"" + map + "\" cannot be given to a device: only letters, digits, . _ and -");
        }
        return map;
    }

    /** The number of the app's process, or empty when it does not run. */
    private String process() throws IOException, InterruptedException {
        Adb.Result r = adb.shell(device, "pidof", app.id());
        if (r.out().isEmpty() || r.out().matches("[\\d ]+")) {
            return r.out();
        }
        throw new IOException(Adb.explain(r.out()));
    }

    private void listen(String process) throws IOException {
        Process p = adb.start("-s", device.serial(), "logcat", "-v", "tag", "--pid=" + process.split(" ")[0]);
        logcat = p;
        Thread reading = new Thread(() -> {
            try (BufferedReader lines = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                    take(line, device.name(), log);
                }
            } catch (IOException e) {
                // the run has ended
            }
        }, "editor-device-log");
        reading.setDaemon(true);
        reading.start();
    }

    /**
     * One line of the device's log. Android and its libraries write a lot under names of their own: that shows only
     * with "All", unless it is an error. The engine's names are in small letters.
     */
    static void take(String line, String device, LogLines log) {
        Matcher m = LOG_LINE.matcher(line);
        if (!m.matches()) {
            return;   // "beginning of main"
        }
        String tag = m.group(2);
        boolean warns = m.group(3).startsWith(WARNS);
        String text = warns ? m.group(3).substring(WARNS.length()) : m.group(3);
        LogLevel level = switch (m.group(1)) {
            case "E", "F", "A" -> LogLevel.ERROR;
            case "W" -> LogLevel.WARN;
            case "I" -> warns ? LogLevel.WARN : LogLevel.INFO;
            default -> LogLevel.DEBUG;
        };
        if (level != LogLevel.ERROR && !OWN_TAG.matcher(tag).matches()) {
            level = LogLevel.DEBUG;
        }
        if (text.startsWith("\tat ") || text.startsWith("\t... ") || text.startsWith("Caused by: ")) {
            log.more(level, text.replace("\t", "    "));
        } else {
            log.write(level, device + " " + tag, text, null);
        }
    }

    /** @param folder with what the Android build says it has made */
    static App read(Path folder) throws IOException {
        Path file = folder.resolve("output-metadata.json");
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            String id = json.getString("applicationId");
            Path apk = folder.resolve(json.get("elements").get(0).getString("outputFile"));
            if (!Files.isRegularFile(apk)) {
                throw new IOException("The build made no " + apk);
            }
            return new App(id, apk);
        } catch (RuntimeException e) {
            throw new IOException(file + " cannot be read: " + e.getMessage(), e);
        }
    }

    /** The steps in order, for showing. */
    static List<Step> steps() {
        return List.of(Step.BUILD, Step.INSTALL, Step.START, Step.RUNNING);
    }
}
