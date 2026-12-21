package dev.ember3d.nav;

import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks ember-nav against the Android-safety, reflection, file-access and public API rules, that recast4j stays in the
 * internal package and that only the nav worker owns a thread (F3-095).
 */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        List<ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRulesWithWorker("dev.ember3d.nav",
                "dev.ember3d.nav.internal.NavWorker"));
        rules.add(EmberArchitectureRules.recastOnlyInternalRule("dev.ember3d"));
        return EmberArchitectureRules.asTests(EmberArchitectureRules.importProductionClasses("dev.ember3d.nav"),
                rules);
    }
}
