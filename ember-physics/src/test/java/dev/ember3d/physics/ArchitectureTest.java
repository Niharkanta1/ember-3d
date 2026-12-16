package dev.ember3d.physics;

import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks ember-physics against the Android-safety, reflection, file-access and public API rules, and that the physics
 * library stays in the internal package (F3-060).
 */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        List<ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRules("dev.ember3d.physics"));
        rules.add(EmberArchitectureRules.joltOnlyInternalRule("dev.ember3d"));
        return EmberArchitectureRules.asTests(EmberArchitectureRules.importProductionClasses("dev.ember3d.physics"),
                rules);
    }
}
