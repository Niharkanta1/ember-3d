package dev.ember3d.games.tumble;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks the game's shared code against the Android-safety, reflection, file-access and public API rules, and its
 * package layout by feature (F3-091): the root holds the configuration and the components; the feature packages
 * form no cycles; only the screens in {@code scene} put the features together; the valley's own code uses none of
 * the others.
 */
class TumbleArchitectureTest {

    static final String ROOT = "dev.ember3d.games.tumble";
    /** The feature packages of F3-091; F3-092 and F3-093 add enemy, boss, item and save. */
    static final String[] FEATURES = {"world", "player", "camera", "weapon", "ui", "scene"};

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        JavaClasses production = EmberArchitectureRules.importProductionClasses(ROOT);
        List<ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRules(ROOT));
        rules.addAll(layoutRules());
        return EmberArchitectureRules.asTests(production, rules);
    }

    static List<ArchRule> layoutRules() {
        String[] packages = new String[FEATURES.length + 1];
        packages[0] = ROOT;
        for (int i = 0; i < FEATURES.length; i++) {
            packages[i + 1] = ROOT + "." + FEATURES[i];
        }
        return List.of(
                classes().that().resideInAPackage(ROOT + "..").should().resideInAnyPackage(packages)
                        .because("the game's code is in its feature packages (F3-091)"),
                EmberArchitectureRules.noPackageCyclesRule(ROOT),
                noClasses().that().resideInAnyPackage(feature("world"), feature("player"), feature("camera"),
                        feature("weapon"), feature("ui")).should().dependOnClassesThat()
                        .resideInAPackage(feature("scene"))
                        .because("only the screens put the features together"),
                noClasses().that().resideInAPackage(feature("world")).should().dependOnClassesThat()
                        .resideInAnyPackage(feature("player"), feature("camera"), feature("weapon"), feature("ui"))
                        .because("the valley is made without the player, the camera, the weapons or the HUD"));
    }

    private static String feature(String name) {
        return ROOT + "." + name + "..";
    }
}
