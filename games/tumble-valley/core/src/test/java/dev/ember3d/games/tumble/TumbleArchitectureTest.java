package dev.ember3d.games.tumble;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;
import dev.ember3d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks the game's shared code against the Android-safety, reflection, file-access and public API rules, and its
 * package layout by feature (F3-091): the root holds the configuration and the components; the feature packages
 * form no cycles; only the screens in {@code scene} put the features together; the valley's own code uses none of
 * the others; the enemies and the boss (F3-092) know the valley but not the player, the camera, the weapons or the HUD,
 * and the enemies do not know the boss; the items and the saving (F3-093) know no other feature but the valley, and
 * the weapons know neither the items nor the HUD.
 */
class TumbleArchitectureTest {

    static final String ROOT = "dev.ember3d.games.tumble";
    /** The feature packages of F3-091, F3-092 and F3-093. */
    static final String[] FEATURES = {"world", "player", "camera", "weapon", "item", "save", "enemy", "boss", "ui",
        "scene"};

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
                        feature("weapon"), feature("item"), feature("save"), feature("enemy"), feature("boss"),
                        feature("ui")).should()
                        .dependOnClassesThat().resideInAPackage(feature("scene"))
                        .because("only the screens put the features together"),
                noClasses().that().resideInAPackage(feature("world")).should().dependOnClassesThat()
                        .resideInAnyPackage(feature("player"), feature("camera"), feature("weapon"), feature("item"),
                                feature("save"), feature("enemy"), feature("boss"), feature("ui"))
                        .because("the valley is made without the player, the camera, the weapons, the foes or the HUD"),
                noClasses().that().resideInAnyPackage(feature("enemy"), feature("boss")).should()
                        .dependOnClassesThat().resideInAnyPackage(feature("player"), feature("camera"),
                                feature("weapon"), feature("ui"))
                        .because("the foes are told the player's entity and the health system, and nothing more"),
                noClasses().that().resideInAPackage(feature("enemy")).should().dependOnClassesThat()
                        .resideInAPackage(feature("boss"))
                        .because("the boss uses the enemies (its called Scuttlers), not the other way"),
                noClasses().that().resideInAPackage(feature("item")).should().dependOnClassesThat()
                        .resideInAnyPackage(feature("player"), feature("camera"), feature("weapon"), feature("save"),
                                feature("enemy"), feature("boss"), feature("ui"))
                        .because("items do what they do through the kits; ammo and weapons go to their Supplies"),
                noClasses().that().resideInAPackage(feature("save")).should().dependOnClassesThat()
                        .resideInAnyPackage(packagesBut("save"))
                        .because("a save holds data, filled and read by the screens"),
                noClasses().that().resideInAPackage(feature("weapon")).should().dependOnClassesThat()
                        .resideInAnyPackage(feature("item"), feature("ui"), feature("camera"), feature("save"))
                        .because("the weapons are given ammo and weapons by the screens"));
    }

    /** Every feature package but {@code name}. */
    private static String[] packagesBut(String name) {
        return Arrays.stream(FEATURES).filter(f -> !f.equals(name)).map(TumbleArchitectureTest::feature)
                .toArray(String[]::new);
    }

    private static String feature(String name) {
        return ROOT + "." + name + "..";
    }
}
