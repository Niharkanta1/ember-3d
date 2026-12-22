package dev.ember3d.editor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** An adb with one phone that does what it is told (F3-108). */
class FakeAdb extends Adb {

    final List<String> asked = new CopyOnWriteArrayList<>();
    volatile String installs = "Performing Streamed Install\nSuccess";
    volatile String process = "";
    volatile boolean unplugged;

    FakeAdb() {
        super(Path.of("adb"));
    }

    @Override
    Result run(int seconds, String... arguments) {
        String all = String.join(" ", arguments);
        asked.add(all);
        if (all.equals("devices -l")) {
            return new Result(0, unplugged ? "" : "fake1 device model:Test_Phone\nfake2 unauthorized");
        } else if (unplugged) {
            return new Result(1, "adb.exe: device 'fake1' not found");
        } else if (all.contains(" install ")) {
            return new Result(installs.contains("Success") ? 0 : 1, installs);
        } else if (all.contains("resolve-activity")) {
            String app = arguments[arguments.length - 1];
            return new Result(0, "priority=0 preferredOrder=0\n" + app + "/" + app + ".android.AndroidLauncher");
        } else if (all.contains("am start")) {
            process = "4711";
            return new Result(0, "Status: ok");
        } else if (all.contains("am force-stop")) {
            process = "";
        } else if (all.contains("pidof")) {
            return new Result(process.isEmpty() ? 1 : 0, process);
        } else if (all.endsWith("version.release")) {
            return new Result(0, "13");
        } else if (all.endsWith("version.sdk")) {
            return new Result(0, "33");
        }
        return new Result(0, "");
    }

    /** The log: a program that every computer with Java has. */
    @Override
    Process start(String... arguments) throws IOException {
        asked.add(String.join(" ", arguments));
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-version")
                .redirectErrorStream(true).start();
    }
}
