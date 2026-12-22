package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.core.LogLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The way of an app to a device, with a phone that is not there (F3-108). */
class DeviceRunTest {

    private static final Device PHONE = new Device("fake1", "Test Phone", "13", 33, Device.State.READY);

    @TempDir
    Path dir;
    private final FakeAdb adb = new FakeAdb();
    private final LogLines log = new LogLines();

    @BeforeEach
    void built() throws IOException {
        Path out = Files.createDirectories(dir.resolve("build/outputs/apk/debug"));
        Files.writeString(out.resolve("app-debug.apk"), "");
        Files.writeString(out.resolve("output-metadata.json"), "{ \"version\": 3, \"applicationId\": \"dev.x\", "
                + "\"elements\": [ { \"outputFile\": \"app-debug.apk\" } ] }");
    }

    private static void until(BooleanSupplier reached) throws InterruptedException {
        for (int i = 0; i < 500 && !reached.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        assertThat(reached.getAsBoolean()).isTrue();
    }

    @Test
    void installsOverTheOldAppAndStartsTheMap() throws Exception {
        DeviceRun run = new DeviceRun(adb, PHONE, dir, "map.yard", log);
        assertThat(run.isBusy()).isTrue();
        run.built(true);
        until(run::isRunning);
        assertThat(adb.asked).anyMatch(a -> a.startsWith("-s fake1 install -r -t ") && a.endsWith("app-debug.apk"))
                .contains("-s fake1 shell am start -S -W -n dev.x/dev.x.android.AndroidLauncher "
                        + "--es ember.map map.yard")
                .contains("-s fake1 logcat -v tag --pid=4711")
                .noneMatch(a -> a.contains("uninstall"));
        run.stopApp();
        until(() -> run.step() == DeviceRun.Step.ENDED);
        assertThat(adb.asked).contains("-s fake1 shell am force-stop dev.x");
        assertThat(run.error()).isNull();
    }

    @Test
    void theWholeGameStartsWithoutAMap() throws Exception {
        DeviceRun run = new DeviceRun(adb, PHONE, dir, null, log);
        run.built(true);
        until(run::isRunning);
        assertThat(adb.asked).noneMatch(a -> a.contains("ember.map"));
        adb.unplugged = true;
        until(() -> run.error() != null);
        assertThat(run.error()).isEqualTo("The device was unplugged");
    }

    @Test
    void aStepThatFailsEndsTheRun() throws Exception {
        adb.installs = "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match]";
        DeviceRun run = new DeviceRun(adb, PHONE, dir, null, log);
        run.built(true);
        until(() -> run.error() != null);
        assertThat(run.step()).isEqualTo(DeviceRun.Step.INSTALL);
        assertThat(run.isBusy()).isFalse();
        assertThat(adb.asked).noneMatch(a -> a.contains("am start") || a.contains("uninstall"));
    }

    @Test
    void aCancelledBuildInstallsNothing() {
        DeviceRun run = new DeviceRun(adb, PHONE, dir, null, log);
        run.cancel();
        run.built(true);
        assertThat(run.error()).isEqualTo("Cancelled");
        assertThat(adb.asked).isEmpty();
    }

    @Test
    void onlyPlainIdsReachTheDevicesShell() throws IOException {
        assertThat(DeviceRun.mapId("map.side-level_2")).isEqualTo("map.side-level_2");
        assertThatThrownBy(() -> DeviceRun.mapId("map.x; rm -r /sdcard")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> DeviceRun.mapId("map.x\nreboot")).isInstanceOf(IOException.class);
    }

    @Test
    void theDevicesLogKeepsItsLevelsAndNamesTheDevice() {
        DeviceRun.take("--------- beginning of main", "Phone", log);
        DeviceRun.take("I/scene   : Entered YardScene (stack depth 1)", "Phone", log);
        DeviceRun.take("I/time    : [WARN] Dropped 2 fixed step(s)", "Phone", log);
        DeviceRun.take("W/OpenGLRenderer: something of Android", "Phone", log);
        DeviceRun.take("E/AndroidRuntime: java.lang.IllegalStateException: broken", "Phone", log);
        DeviceRun.take("E/AndroidRuntime: \tat dev.x.Y.z(Y.java:12)", "Phone", log);
        assertThat(log.filtered(LogLevel.INFO, ""))
                .extracting(l -> l.text().replaceFirst("^\\d\\d:\\d\\d:\\d\\d  ", ""))
                .containsExactly("Phone scene: Entered YardScene (stack depth 1)",
                        "Phone time: Dropped 2 fixed step(s)",
                        "Phone AndroidRuntime: java.lang.IllegalStateException: broken",
                        "        at dev.x.Y.z(Y.java:12)");
        assertThat(log.filtered(LogLevel.WARN, "Dropped")).as("the engine's own warnings").hasSize(1);
        assertThat(log.filtered(LogLevel.DEBUG, "OpenGLRenderer")).hasSize(1);
    }
}
