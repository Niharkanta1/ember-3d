package dev.ember3d.kit.common;

import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks kit-gameplay against the Android-safety, reflection, file-access and public API rules, and ADR3-007's feature
 * package rules (F3-008).
 */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        List<ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRules("dev.ember3d.kit"));
        rules.addAll(EmberArchitectureRules.kitFeatureRules("dev.ember3d.kit"));
        return EmberArchitectureRules.asTests(EmberArchitectureRules.importProductionClasses("dev.ember3d.kit"), rules);
    }
}
