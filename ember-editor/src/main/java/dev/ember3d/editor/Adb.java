package dev.ember3d.editor;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the Android SDK's {@code adb} (F3-108). Arguments go as a list, never through a shell of this computer. It
 * installs over an app and starts and stops it; it never removes one.
 */
class Adb {

    /** What a command has written, errors too. */
    record Result(int code, String out) {
    }

    private static final int SECONDS = 20;
    private static final Pattern DEVICE = Pattern.compile("(\\S+)\\s+(device|unauthorized|offline|authorizing"
            + "|connecting|recovery|sideload|bootloader|no permissions)\\b(.*)");
    private static final Pattern MODEL = Pattern.compile("\\bmodel:(\\S+)");

    private final Path program;
    private boolean serverAsked;

    Adb(Path program) {
        this.program = program;
    }

    /** The adb of {@code ANDROID_HOME}, else of {@code sdk.dir} in local.properties; null if neither has one. */
    static Adb find(Path repo, Map<String, String> environment) {
        for (String sdk : new String[] {environment.get("ANDROID_HOME"), sdkDir(repo)}) {
            if (sdk == null || sdk.isBlank()) {
                continue;
            }
            for (String name : List.of("adb.exe", "adb")) {
                Path adb = Path.of(sdk, "platform-tools", name);
                if (Files.isRegularFile(adb)) {
                    return new Adb(adb);
                }
            }
        }
        return null;
    }

    private static String sdkDir(Path repo) {
        try {
            Properties p = new Properties();
            p.load(new StringReader(Files.readString(repo.resolve("local.properties"))));
            return p.getProperty("sdk.dir");
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    /** Runs a command to its end, or for so many seconds. */
    Result run(int seconds, String... arguments) throws IOException, InterruptedException {
        Process p = start(arguments);
        CompletableFuture<String> out = CompletableFuture.supplyAsync(() -> {
            try {
                return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try {
            if (!p.waitFor(seconds, TimeUnit.SECONDS)) {
                throw new IOException("adb " + arguments[0] + " gave no answer for " + seconds + " s");
            }
            return new Result(p.exitValue(), out.get(5, TimeUnit.SECONDS).strip());
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IOException("adb's answer cannot be read", e);
        } finally {
            p.destroy();   // also when the waiting was interrupted
        }
    }

    /** Starts a command that goes on, such as the log. */
    Process start(String... arguments) throws IOException {
        startServer();
        List<String> command = new ArrayList<>();
        command.add(program.toString());
        command.addAll(List.of(arguments));
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        p.getOutputStream().close();
        return p;
    }

    /** A server started by another command would keep that one's output open for good. */
    private synchronized void startServer() throws IOException {
        if (serverAsked) {
            return;
        }
        serverAsked = true;
        Process p = new ProcessBuilder(program.toString(), "start-server")
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            p.waitFor(SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    Result shell(Device device, String... words) throws IOException, InterruptedException {
        String[] all = new String[words.length + 3];
        all[0] = "-s";
        all[1] = device.serial();
        all[2] = "shell";
        System.arraycopy(words, 0, all, 3, words.length);
        return run(SECONDS, all);
    }

    /** What is connected; versions are asked for only of devices that are not among the known ones. */
    List<Device> devices(List<Device> known) throws IOException, InterruptedException {
        Result r = run(SECONDS, "devices", "-l");
        if (r.code() != 0) {
            throw new IOException(r.out());
        }
        List<Device> out = new ArrayList<>();
        for (Device d : parse(r.out())) {
            Device before = known.stream().filter(k -> k.serial().equals(d.serial())
                    && k.state() == Device.State.READY && k.api() > 0).findFirst().orElse(null);
            out.add(d.state() != Device.State.READY ? d : before != null ? before : withVersion(d));
        }
        return out;
    }

    private Device withVersion(Device d) throws IOException, InterruptedException {
        String android = shell(d, "getprop", "ro.build.version.release").out();
        String api = shell(d, "getprop", "ro.build.version.sdk").out();
        String name = shell(d, "getprop", d.serial().startsWith("emulator-") ? "ro.boot.qemu.avd_name"
                : "ro.product.marketname").out();
        return api.matches("\\d+") ? new Device(d.serial(), name.isBlank() ? d.name() : name.replace('_', ' '), android,
                Integer.parseInt(api), d.state())
                : new Device(d.serial(), d.name(), "", 0, Device.State.OFFLINE);   // still starting, or just gone
    }

    /** The lines of {@code adb devices -l}, without versions. */
    static List<Device> parse(String text) {
        List<Device> out = new ArrayList<>();
        for (String line : text.split("\\R")) {
            Matcher m = DEVICE.matcher(line.strip());
            if (!m.matches()) {
                continue;   // the heading, or words of the server
            }
            Matcher model = MODEL.matcher(m.group(3));
            Device.State state = switch (m.group(2)) {
                case "device" -> Device.State.READY;
                case "unauthorized", "authorizing", "no permissions" -> Device.State.NOT_ALLOWED;
                default -> Device.State.OFFLINE;
            };
            out.add(new Device(m.group(1), model.find() ? model.group(1).replace('_', ' ') : m.group(1), "", 0, state));
        }
        return out;
    }

    /** What an answer of adb means for the user. */
    static String explain(String out) {
        String text = out.toUpperCase(Locale.ROOT);
        if (text.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE")) {
            return "The app on the device was signed by another computer. Only you can uninstall it there; its saves "
                    + "are lost then";
        }
        if (text.contains("INSTALL_FAILED_VERSION_DOWNGRADE")) {
            return "The app on the device is a newer version than this one";
        }
        if (text.contains("INSUFFICIENT_STORAGE")) {
            return "There is no room on the device";
        }
        if (text.contains("INSTALL_FAILED_OLDER_SDK")) {
            return "The device's Android is too old for this game";
        }
        if (text.contains("INSTALL_FAILED_NO_MATCHING_ABIS")) {
            return "The game has no native libraries for this device's processor";
        }
        if (text.contains("INSTALL_FAILED_USER_RESTRICTED") || text.contains("INSTALL_FAILED_ABORTED")) {
            return "The device refused. Allow installing over USB in its developer options, and look for a question on "
                    + "its screen";
        }
        if (text.contains("UNAUTHORIZED")) {
            return "Allow USB debugging on the phone";
        }
        if (text.contains("NOT FOUND") && text.contains("DEVICE") || text.contains("NO DEVICES")
                || text.contains("DEVICE OFFLINE") || text.contains("ERROR: CLOSED")) {
            return "The device was unplugged";
        }
        String[] lines = out.strip().split("\\R");
        return lines[lines.length - 1];
    }
}
