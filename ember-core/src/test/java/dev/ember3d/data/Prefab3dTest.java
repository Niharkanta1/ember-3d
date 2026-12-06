package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.TestComponents.Kitchen;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The 3D parts of the data layer (F3-003): Vector3 and rotation fields, 3D spawning, reset. */
class Prefab3dTest {

    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibraryTest.FakeAssets assets = new PrefabLibraryTest.FakeAssets();
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
    final World world = new World(false);

    Prefab3dTest() {
        new TestComponents.Setup().register(registry);
    }

    /** Same rotation (q and -q are the same rotation), within a small angle. */
    static boolean sameRotation(Quaternion a, Quaternion b) {
        return Math.abs(a.dot(b)) > 0.99999f;
    }

    static Quaternion euler(float yaw, float pitch, float roll) {
        return new Quaternion().setEulerAngles(yaw, pitch, roll);
    }

    @Test
    void vector3FieldsFromBothJsonFormsAndFromJavaValues() {
        assets.put("k", """
                { "version": 1, "components": { "Kitchen": { "v3": { "y": 2, "z": -3 }, "aim": [1, 2, 3] } } }
                """);
        Vector3 given = new Vector3(7f, 8f, 9f);

        int e = prefabs.spawn(world, "k", 0f, 0f, 0f);
        int o = prefabs.spawn(world, "k", 0f, 0f, 0f, Map.of("v3", given, "aim", given));

        Kitchen k = world.get(e, Kitchen.class);
        assertThat(k.v3).isEqualTo(new Vector3(0f, 2f, -3f));
        assertThat(k.aim).isEqualTo(new Vector3(1f, 2f, 3f));
        Kitchen ko = world.get(o, Kitchen.class);
        assertThat(ko.v3).isEqualTo(given).isNotSameAs(given);
        assertThat(ko.aim).as("a copy, never the caller's object").isEqualTo(given).isNotSameAs(given);
    }

    @Test
    void rotationFieldsAreEulerDegreesInJsonAndQuaternionsInCode() {
        assets.put("k", """
                { "version": 1, "components": { "Kitchen": { "facing": [90, 30, 0], "turn": { "yaw": -45, "roll": 10 } } } }
                """);
        Quaternion given = new Quaternion(0f, 2f, 0f, 2f);   // not normalised: 90 degrees about Y

        int e = prefabs.spawn(world, "k", 0f, 0f, 0f);
        int o = prefabs.spawn(world, "k", 0f, 0f, 0f, Map.of("Kitchen.facing", given, "turn", given));

        Kitchen k = world.get(e, Kitchen.class);
        assertThat(sameRotation(k.facing, euler(90f, 30f, 0f))).isTrue();
        assertThat(sameRotation(k.turn, euler(-45f, 0f, 10f))).isTrue();
        Kitchen ko = world.get(o, Kitchen.class);
        assertThat(sameRotation(ko.facing, euler(90f, 0f, 0f))).isTrue();
        assertThat(ko.facing.len()).as("normalised").isCloseTo(1f, org.assertj.core.api.Assertions.within(1e-6f));
        assertThat(ko.turn).isNotSameAs(given);
        assertThat(given).as("the caller's object is untouched").isEqualTo(new Quaternion(0f, 2f, 0f, 2f));
    }

    @Test
    void badVectorsAndRotationsSayTheExpectedFormat() {
        assets.put("bad", """
                { "version": 1, "components": { "Kitchen": {
                  "v3": [1, 2], "aim": "up", "facing": [90, 0], "turn": { "yaw": 1, "w": 1 } } } }
                """);

        PrefabException e = catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "bad", 0f, 0f, 0f));

        assertThat(e.problems()).containsExactly(
                "prefabs/bad.json: Kitchen.v3: expected a vector ([x, y, z] or {x, y, z}) for Vector3, got a list of 2",
                "prefabs/bad.json: Kitchen.aim: expected a vector ([x, y, z] or {x, y, z}) for Vector3, got string "
                        + "\"up\"",
                "prefabs/bad.json: Kitchen.facing: expected a rotation ([yaw, pitch, roll] in degrees or {yaw, pitch, "
                        + "roll}) for Quaternion, got a list of 2",
                "prefabs/bad.json: Kitchen.turn: unknown key \"w\"");
        assets.put("k", "{ \"version\": 1, \"components\": { \"Kitchen\": {} } }");
        PrefabException zero = catchThrowableOfType(PrefabException.class,
                () -> prefabs.spawn(world, "k", 0f, 0f, 0f, Map.of("turn", new Quaternion(0f, 0f, 0f, 0f))));
        assertThat(zero.problems()).containsExactly(
                "override \"turn\": Kitchen.turn: a rotation must not be the zero quaternion");
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void aPrefabCanShowAModel() {
        assets.put("crate", """
                { "version": 1, "components": { "Model": { "asset": "model.crate" } } }
                """);
        assets.put("hidden", """
                { "version": 1, "components": { "Model": { "asset": "model.crate", "visible": false } } }
                """);

        Model shown = world.get(prefabs.spawn(world, "crate", 0f, 0f, 0f), Model.class);
        Model hidden = world.get(prefabs.spawn(world, "hidden", 0f, 0f, 0f), Model.class);

        assertThat(shown.asset).isEqualTo("model.crate");
        assertThat(shown.visible).isTrue();
        assertThat(hidden.visible).isFalse();
    }

    @Test
    void spawnPlacesTheTransformWithThePrefabRotationAndScaleWithoutInterpolating() {
        assets.put("crate", """
                { "version": 1, "components": { "Transform": { "position": [9, 9, 9], "rotation": [180, 0, 0],
                  "scale": [2, 2, 2] } } }
                """);
        assets.put("bare", "{ \"version\": 1, \"components\": { \"Health\": {} } }");

        int crate = prefabs.spawn(world, "crate", 1f, 2f, 3f);
        int bare = prefabs.spawn(world, "bare", -4f, 0f, 5f);

        Transform t = world.get(crate, Transform.class);
        assertThat(t.position).as("the spawn position wins").isEqualTo(new Vector3(1f, 2f, 3f));
        assertThat(sameRotation(t.rotation, euler(180f, 0f, 0f))).isTrue();
        assertThat(t.scale).isEqualTo(new Vector3(2f, 2f, 2f));
        assertNoBlend(t);
        Transform b = world.get(bare, Transform.class);
        assertThat(b.position).isEqualTo(new Vector3(-4f, 0f, 5f));
        assertThat(sameRotation(b.rotation, new Quaternion())).isTrue();
        assertThat(b.scale).isEqualTo(new Vector3(1f, 1f, 1f));
        assertNoBlend(b);
    }

    @Test
    void transformOverridesDoNotInterpolateEither() {
        assets.put("crate", "{ \"version\": 1, \"components\": { \"Transform\": { \"scale\": [2, 2, 2] } } }");
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("Transform.position", new Vector3(5f, 0f, 5f));
        overrides.put("rotation", euler(90f, 0f, 0f));
        overrides.put("Transform.scale", new Vector3(3f, 3f, 3f));

        int e = prefabs.spawn(world, "crate", 0f, 0f, 0f, overrides);

        Transform t = world.get(e, Transform.class);
        assertThat(t.position).isEqualTo(new Vector3(5f, 0f, 5f));
        assertThat(sameRotation(t.rotation, euler(90f, 0f, 0f))).isTrue();
        assertThat(t.scale).isEqualTo(new Vector3(3f, 3f, 3f));
        assertNoBlend(t);
    }

    private static void assertNoBlend(Transform t) {
        assertThat(t.getInterpolatedPosition(0f, new Vector3())).isEqualTo(t.position);
        assertThat(t.getInterpolatedRotation(0f, new Quaternion()).equals(t.rotation)).isTrue();
        assertThat(t.getInterpolatedScale(0f, new Vector3())).isEqualTo(t.scale);
    }

    @Test
    void resetPutsVector3AndRotationFieldsBack() {
        assets.put("k", """
                { "version": 1, "components": { "Kitchen": { "v3": [1, 2, 3], "facing": [45, 0, 0], "turn": [0, 10, 0] } } }
                """);
        Kitchen k = new Kitchen();
        k.v3.set(9f, 9f, 9f);
        k.facing.set(euler(0f, 90f, 0f));
        k.mode = TestComponents.Mode.ANGRY;
        Transform t = new Transform();
        t.position.set(4f, 4f, 4f);

        prefabs.reset("k", List.of(k, t));
        Kitchen again = new Kitchen();
        prefabs.reset("k", List.of(again));

        assertThat(k.v3).isEqualTo(new Vector3(1f, 2f, 3f));
        assertThat(sameRotation(k.facing, euler(45f, 0f, 0f))).isTrue();
        assertThat(sameRotation(k.turn, euler(0f, 10f, 0f))).isTrue();
        assertThat(k.mode).as("enum fields reset too (fixed in I3-030)").isEqualTo(TestComponents.Mode.CALM);
        assertThat(again.turn).as("each instance gets its own rotation").isNotSameAs(k.turn);
        assertThat(t.position).as("Transform is left alone").isEqualTo(new Vector3(4f, 4f, 4f));
    }

    // ---- the worked example of F3-003 ----

    public static final class Health {
        public int max = 1;
    }

    public enum Mode { CALM, ANGRY }

    public static final class Enemy {
        public float speed = 2.5f;
        public Mode mode = Mode.CALM;
    }

    public static final class ShooterComponents implements ComponentSetup {
        @Override
        public void register(ComponentRegistry r) {
            r.register(Health.class, Health::new)
                    .register(Enemy.class, Enemy::new);
        }
    }

    @Test
    void workedExample() {
        ComponentRegistry r = new ComponentRegistry();
        new ShooterComponents().register(r);
        PrefabLibraryTest.FakeAssets files = new PrefabLibraryTest.FakeAssets();
        PrefabLibrary library = new PrefabLibrary(r, files, new DefaultEventBus(false));
        files.put("prefab.grunt", """
                { "version": 1, "components": {
                    "Transform": { "rotation": [180, 0, 0] },
                    "Enemy": { "walkSpeed": 3.5, "mode": "ANGRY" },
                    "Health": { "max": 4 } } }
                """);
        library.setVersion(2);
        library.addMigration(1, json -> {   // version 2 renamed Enemy.walkSpeed to speed
            JsonValue speed = json.get("components").get("Enemy").get("walkSpeed");
            speed.name = "speed";
            return json;
        });

        int grunt = library.spawn(world, "prefab.grunt", 12f, 0f, -4f);
        int boss = library.spawn(world, "prefab.grunt", 0f, 0f, 0f,
                Map.of("Health.max", 40, "Transform.scale", new Vector3(3, 3, 3), "mode", Mode.CALM));

        assertThat(world.get(grunt, Enemy.class).speed).isEqualTo(3.5f);
        assertThat(world.get(grunt, Enemy.class).mode).isEqualTo(Mode.ANGRY);
        assertThat(world.get(grunt, Transform.class).position).isEqualTo(new Vector3(12f, 0f, -4f));
        assertThat(world.get(boss, Health.class).max).isEqualTo(40);
        assertThat(world.get(boss, Transform.class).scale).isEqualTo(new Vector3(3f, 3f, 3f));
        assertThat(world.get(grunt, Health.class).max).isEqualTo(4);
        assertThat(world.get(boss, Enemy.class).mode).as("an enum constant as an override").isEqualTo(Mode.CALM);
    }
}
