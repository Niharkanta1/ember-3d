package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What adb says, as recorded text (F3-108); no phone is needed. */
class AdbTest {

    private static final String LIST = """
            * daemon not running; starting now at tcp:5037
            * daemon started successfully
            List of devices attached
            a1b2c3d4               device product:RMX3461 model:RMX_3461 device:RE54BFL1 transport_id:5
            emulator-5554          offline transport_id:2
            R58M123ABCD            unauthorized usb:1-4 transport_id:7
            0123456789             no permissions (missing udev rules?); see [http://developer.android.com]

            """;

    @TempDir
    Path dir;

    @Test
    void theListNamesEachDeviceAndItsState() {
        List<Device> devices = Adb.parse(LIST);
        assertThat(devices).extracting(Device::serial).containsExactly("a1b2c3d4", "emulator-5554", "R58M123ABCD",
                "0123456789");
        assertThat(devices).extracting(Device::state).containsExactly(Device.State.READY, Device.State.OFFLINE,
                Device.State.NOT_ALLOWED, Device.State.NOT_ALLOWED);
        assertThat(devices.get(0).name()).isEqualTo("RMX 3461");
        assertThat(devices.get(2).name()).as("no model is told").isEqualTo("R58M123ABCD");
        assertThat(devices.get(2).problem()).isEqualTo("Allow USB debugging on the phone");
        assertThat(Adb.parse("List of devices attached\n")).isEmpty();
    }

    @Test
    void versionsAreAskedForOnce() throws Exception {
        List<String> asked = new ArrayList<>();
        Adb adb = new Adb(Path.of("adb")) {
            @Override
            Result run(int seconds, String... arguments) {
                String all = String.join(" ", arguments);
                asked.add(all);
                return new Result(0, all.equals("devices -l") ? "a1 device model:Old_One\nb2 device model:New_One"
                        : all.endsWith("version.release") ? all.contains("a1") ? "9" : "13"
                        : all.endsWith("version.sdk") ? all.contains("a1") ? "28" : "33" : "");
            }
        };
        List<Device> devices = adb.devices(List.of());
        assertThat(devices).containsExactly(new Device("a1", "Old One", "9", 28, Device.State.READY),
                new Device("b2", "New One", "13", 33, Device.State.READY));
        assertThat(devices.get(0).problem()).isEqualTo("Android 9 is too old; 10 is needed");
        assertThat(devices.get(1).problem()).isNull();
        asked.clear();
        assertThat(adb.devices(devices)).isEqualTo(devices);
        assertThat(asked).containsExactly("devices -l");
    }

    @Test
    void failuresSayWhatToDo() {
        assertThat(Adb.explain("Performing Streamed Install\nadb: failed to install x.apk: Failure "
                + "[INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package dev.x signatures do not match]"))
                .contains("signed by another computer").contains("Only you can uninstall it").contains("saves");
        assertThat(Adb.explain("Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]"))
                .contains("Allow installing over USB");
        assertThat(Adb.explain("adb.exe: device 'a1b2c3d4' not found")).isEqualTo("The device was unplugged");
        assertThat(Adb.explain("error: no devices/emulators found")).isEqualTo("The device was unplugged");
        assertThat(Adb.explain("error: device unauthorized.\nThis adb server's $ADB_VENDOR_KEYS is not set"))
                .isEqualTo("Allow USB debugging on the phone");
        assertThat(Adb.explain("one\nFailure [SOMETHING_NEW]")).isEqualTo("Failure [SOMETHING_NEW]");
    }

    @Test
    void adbIsFoundInOneOfTwoPlaces() throws IOException {
        assertThat(Adb.find(dir, Map.of())).isNull();
        Path sdk = dir.resolve("sdk");
        Files.writeString(dir.resolve("local.properties"), "sdk.dir=" + sdk.toString().replace("\\", "\\\\"));
        assertThat(Adb.find(dir, Map.of())).isNull();
        Files.createDirectories(sdk.resolve("platform-tools"));
        Files.writeString(sdk.resolve("platform-tools/adb.exe"), "");
        assertThat(Adb.find(dir, Map.of())).isNotNull();
        assertThat(Adb.find(dir, Map.of("ANDROID_HOME", dir.resolve("gone").toString()))).isNotNull();
    }
}
