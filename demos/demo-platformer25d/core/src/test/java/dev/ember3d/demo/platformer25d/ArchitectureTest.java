package dev.ember3d.demo.platformer25d;

import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Checks the demo's shared code against the Android-safety, reflection, file-access and public API rules. */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        return EmberArchitectureRules.asTests(
                EmberArchitectureRules.importProductionClasses("dev.ember3d.demo.platformer25d"),
                EmberArchitectureRules.kitRules("dev.ember3d.demo.platformer25d"));
    }
}
