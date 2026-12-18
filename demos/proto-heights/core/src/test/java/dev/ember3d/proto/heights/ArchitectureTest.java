package dev.ember3d.proto.heights;

import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Checks the prototype's shared code against the Android-safety, reflection, file-access and public API rules. */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        return EmberArchitectureRules.asTests(
                EmberArchitectureRules.importProductionClasses("dev.ember3d.proto.heights"),
                EmberArchitectureRules.kitRules("dev.ember3d.proto.heights"));
    }
}
