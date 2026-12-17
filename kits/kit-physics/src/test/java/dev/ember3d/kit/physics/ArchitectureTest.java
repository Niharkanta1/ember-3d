package dev.ember3d.kit.physics;

import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Checks kit-physics against the Android-safety, reflection, file-access and public API rules (F3-064). */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        List<ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRules("dev.ember3d.kit.physics"));
        rules.add(EmberArchitectureRules.joltOnlyInternalRule("dev.ember3d"));
        return EmberArchitectureRules.asTests(
                EmberArchitectureRules.importProductionClasses("dev.ember3d.kit.physics"), rules);
    }
}
