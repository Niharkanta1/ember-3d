package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.data.TestComponents.Health;
import dev.ember3d.data.TestComponents.Kitchen;
import dev.ember3d.data.TestComponents.Mode;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Component registry and JSON prefabs (F3-003, ported from Ember2D F-010), with an in-memory asset service. */
class PrefabLibraryTest {

    /** Prefab JSON by ID; path = "prefabs/" + id + ".json". */
    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();
        int generation;

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return null;
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }

        @Override
        public String path(String id) {
            return "prefabs/" + id + ".json";
        }

        @Override
        public int generation() {
            return generation;
        }
    }

    final ComponentRegistry registry = new ComponentRegistry();
    final FakeAssets assets = new FakeAssets();
    final DefaultEventBus events = new DefaultEventBus(false);
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
    final World world = new World(false);
    final List<EntitySpawned> spawned = new ArrayList<>();

    PrefabLibraryTest() {
        new TestComponents.Setup().register(registry);
        events.onGlobal(EntitySpawned.class, spawned::add);
    }

    @Test
    void registryListsComponentsAndTheirSettableFields() {
        assertThat(registry.names())
                .containsExactly("Transform", "Model", "MaterialParams", "DirectionalLight", "PointLight", "SpotLight",
                        "DetailLevels", "Outline", "GroundShadow", "Flicker", "LightCone", "TopDownCamera", "OrbitCamera", "CameraShake",
                        "FollowCamera", "SideCamera", "FirstPersonCamera", "StrategyCamera", "ShoulderCamera",
                        "ViewModel", "ViewSight", "CameraZone",
                        "EnvironmentArea", "ReflectionProbe", "FogVolume",
                        "Collider", "Mover", "Animator",
                        "BakedAnimator", "AnimationLayer", "BoneAttachment", "RootMotion", "AnimationStates", "ParticleEmitter",
                        "EffectSource", "Trail", "BladeTrail", "Beam", "SoundEmitter", "Kitchen", "Walker", "Glider",
                                "Health",
                        "Coin");
        assertThat(registry.types()).contains(Transform.class, Kitchen.class);
        assertThat(registry.fields("Kitchen")).extracting(FieldInfo::name)
                .containsExactly("i", "l", "f", "d", "b", "s", "mode", "color", "tint", "v", "v3", "aim", "facing",
                        "turn", "r", "path", "ref");
        assertThat(registry.fields("Kitchen").get(0)).isEqualTo(new FieldInfo("i", int.class, 1));
        assertThat(registry.fields("Transform")).extracting(FieldInfo::name)
                .containsExactly("position", "rotation", "scale");
        assertThatThrownBy(() -> registry.register(Health.class, Health::new))
                .hasMessageContaining("already registered");
        assertThatThrownBy(() -> registry.register("Other", Health.class, Health::new))
                .hasMessageContaining("already registered as \"Health\"");
        assertThatThrownBy(() -> registry.fields("Nope")).hasMessageContaining("Unknown component \"Nope\"");
    }

    @Test
    void spawnsEveryFieldTypeFromJson() {
        assets.put("kitchen", """
                { "version": 1, "components": {
                  "Kitchen": { "i": 7, "l": 9000000000, "f": 1.5, "d": 2.25, "b": true, "s": "hi", "mode": "ANGRY",
                    "color": "#ff000080", "tint": { "r": 0, "g": 1, "b": 0 }, "v": [3, 4], "v3": [5, 6, 7],
                    "aim": { "x": 1, "z": 2 }, "facing": [90, 0, 0], "turn": { "pitch": 45 },
                    "r": { "x": 1, "y": 2, "width": 3, "height": 4 }, "path": [0, 1, 2, 3] },
                  "Transform": { "rotation": [30, 0, 0], "scale": [2, 3, 4] } } }
                """);

        int e = prefabs.spawn(world, "kitchen", 5f, 6f, 7f);

        Kitchen k = world.get(e, Kitchen.class);
        assertThat(k.i).isEqualTo(7);
        assertThat(k.l).isEqualTo(9_000_000_000L);
        assertThat(k.f).isEqualTo(1.5f);
        assertThat(k.d).isEqualTo(2.25);
        assertThat(k.b).isTrue();
        assertThat(k.s).isEqualTo("hi");
        assertThat(k.mode).isEqualTo(Mode.ANGRY);
        assertThat(k.color).isEqualTo(new Color(1f, 0f, 0f, 128 / 255f));
        assertThat(k.tint).isEqualTo(new Color(0f, 1f, 0f, 1f));
        assertThat(k.v).isEqualTo(new Vector2(3f, 4f));
        assertThat(k.v3).isEqualTo(new Vector3(5f, 6f, 7f));
        assertThat(k.aim).isEqualTo(new Vector3(1f, 0f, 2f));
        assertThat(k.facing.equals(new Quaternion().setEulerAngles(90f, 0f, 0f))).isTrue();
        assertThat(k.turn.equals(new Quaternion().setEulerAngles(0f, 45f, 0f))).isTrue();
        assertThat(k.r).isEqualTo(new Rectangle(1f, 2f, 3f, 4f));
        assertThat(k.path).containsExactly(0f, 1f, 2f, 3f);
        Transform t = world.get(e, Transform.class);
        assertThat(t.position).isEqualTo(new Vector3(5f, 6f, 7f));
        assertThat(t.getInterpolatedPosition(0f, new Vector3())).isEqualTo(t.position);
        assertThat(t.rotation.equals(new Quaternion().setEulerAngles(30f, 0f, 0f))).isTrue();
        assertThat(t.getInterpolatedRotation(0f, new Quaternion()).equals(t.rotation)).isTrue();
        assertThat(t.scale).isEqualTo(new Vector3(2f, 3f, 4f));
        assertThat(t.getInterpolatedScale(0f, new Vector3())).isEqualTo(t.scale);
        assertThat(spawned).containsExactly(new EntitySpawned(e, "kitchen"));
    }

    @Test
    void everySpawnGetsItsOwnComponentsAndTheCacheIsUsed() {
        assets.put("hero", """
                { "version": 1, "components": { "Health": { "max": 3 } } }
                """);
        int a = prefabs.spawn(world, "hero", 0f, 0f, 0f);
        assets.put("hero", "{ \"version\": 1, \"components\": { \"Health\": { \"max\": 99 } } }");   // not re-read
        int b = prefabs.spawn(world, "hero", 1f, 0f, 0f);

        world.get(a, Health.class).max = 50;
        assertThat(world.get(b, Health.class).max).isEqualTo(3);
        assertThat(world.get(b, Transform.class).position.x).as("Transform added when the prefab has none")
                .isEqualTo(1f);
        assertThat(prefabs.contains("hero")).isTrue();
        assertThat(prefabs.contains("villain")).isFalse();
    }

    @Test
    void overridesByComponentFieldOrBareField() {
        assets.put("walker", "{ \"version\": 1, \"components\": { \"Walker\": {}, \"Health\": {} } }");
        EntityRef ref = world.ref(world.create());
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("Walker.speed", 3);         // Integer into float
        overrides.put("max", 7);                  // bare, unique
        overrides.put("target", ref);
        overrides.put("home", new Vector2(1f, 2f));

        int e = prefabs.spawn(world, "walker", 0f, 0f, 0f, overrides);

        assertThat(world.get(e, TestComponents.Walker.class).speed).isEqualTo(3f);
        assertThat(world.get(e, Health.class).max).isEqualTo(7);
        assertThat(world.get(e, TestComponents.Walker.class).target).isSameAs(ref);
        assertThat(world.get(e, TestComponents.Walker.class).home).isEqualTo(new Vector2(1f, 2f));
    }

    @Test
    void badOverridesFailWithoutLeavingAnEntity() {
        assets.put("double", "{ \"version\": 1, \"components\": { \"Walker\": {}, \"Glider\": {} } }");
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("speed", 1f);
        overrides.put("Health.max", 1);
        overrides.put("Walker.speeed", 1f);
        overrides.put("Walker.speed", "fast");
        overrides.put("Glider.speed", 0.5);

        PrefabException e = catchThrowableOfType(PrefabException.class,
                () -> prefabs.spawn(world, "double", 0f, 0f, 0f, overrides));

        assertThat(e.problems()).containsExactly(
                "override \"speed\": field \"speed\" is ambiguous; write one of [Walker.speed, Glider.speed]",
                "override \"Health.max\": prefab \"double\" has no component \"Health\" (it has [Walker, Glider, "
                        + "Transform])",
                "override \"Walker.speeed\": unknown field \"speeed\" of Walker (fields: [speed, target, path, home, "
                        + "zone])",
                "override \"Walker.speed\": Walker.speed: expected a number for float, got string \"fast\"");
        assertThat(world.entityCount()).isZero();
        assertThat(spawned).isEmpty();
    }

    @Test
    void invalidPrefabFilesNameTheFileComponentAndField() {
        assets.put("broken", """
                { "version": 1, "extra": 1, "components": {
                  "Ghost": {},
                  "Kitchen": { "i": 1.5, "nope": 1, "fixed": 4, "anything": 1, "mode": "SLEEPY", "color": "red",
                               "v": [1], "ref": 3, "tint": null },
                  "Health": 3 } }
                """);

        PrefabException e = catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "broken", 0f, 0f, 0f));

        assertThat(e).hasMessageStartingWith("Invalid prefab \"broken\"");
        assertThat(e.problems()).containsExactly(
                "prefabs/broken.json: unknown field \"extra\" (expected version, components, children)",
                "prefabs/broken.json: unknown component \"Ghost\" (registered: [Transform, Model, MaterialParams, "
                        + "DirectionalLight, PointLight, SpotLight, DetailLevels, Outline, GroundShadow, Flicker, LightCone, TopDownCamera, OrbitCamera, CameraShake, FollowCamera, SideCamera, FirstPersonCamera, StrategyCamera, ShoulderCamera, ViewModel, ViewSight, "
                        + "CameraZone, EnvironmentArea, ReflectionProbe, FogVolume, Collider, Mover, Animator, BakedAnimator, "
                        + "AnimationLayer, "
                        + "BoneAttachment, RootMotion, AnimationStates, ParticleEmitter, EffectSource, Trail, "
                        + "BladeTrail, Beam, SoundEmitter, "
                        + "Kitchen, Walker, Glider, Health, Coin])",
                "prefabs/broken.json: Kitchen.i: expected a whole number for int, got 1.5",
                "prefabs/broken.json: Kitchen: unknown field \"nope\" of Kitchen (fields: [i, l, f, d, b, s, mode, "
                        + "color, tint, v, v3, aim, facing, turn, r, path, ref])",
                "prefabs/broken.json: Kitchen: field \"fixed\" of Kitchen has type int (final), which cannot be set "
                        + "from data",
                "prefabs/broken.json: Kitchen: field \"anything\" of Kitchen has type Object, which cannot be set "
                        + "from data",
                "prefabs/broken.json: Kitchen.mode: \"SLEEPY\" is not a Mode (one of CALM, ANGRY)",
                "prefabs/broken.json: Kitchen.color: \"red\" is not a colour (expected \"#RRGGBB\" or \"#RRGGBBAA\")",
                "prefabs/broken.json: Kitchen.v: expected a vector ([x, y] or {x, y}) for Vector2, got a list of 1",
                "prefabs/broken.json: Kitchen.ref: expected an entity reference (set from code) for EntityRef, "
                        + "got number 3",
                "prefabs/broken.json: Kitchen.tint: cannot be null (Color)",
                "prefabs/broken.json: Health: must be an object of field values");
        assertThat(world.entityCount()).isZero();
        assertThatThrownBy(() -> prefabs.spawn(world, "villain", 0f, 0f, 0f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown prefab \"villain\": not in the asset manifest");
    }

    @Test
    void versionsAreCheckedAndMigratedStepByStep() {
        assets.put("v1", "{ \"version\": 1, \"components\": { \"Health\": { \"hp\": 4 } } }");
        assets.put("v3", "{ \"version\": 3, \"components\": {} }");
        assets.put("none", "{ \"components\": {} }");
        prefabs.setVersion(2);

        assertThat(catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "v1", 0f, 0f, 0f)).problems())
                .containsExactly("prefabs/v1.json: no migration from version 1 to 2");

        prefabs.addMigration(1, json -> {   // v2 renamed Health.hp to Health.max
            JsonValue health = json.get("components").get("Health");
            health.get("hp").name = "max";
            return json;
        });
        int e = prefabs.spawn(world, "v1", 0f, 0f, 0f);
        assertThat(world.get(e, Health.class).max).isEqualTo(4);
        assertThat(assets.files.get("v1").get("components").get("Health").has("hp")).as("loaded asset untouched")
                .isTrue();
        assertThat(catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "v3", 0f, 0f, 0f)).problems())
                .containsExactly("prefabs/v3.json: version 3 is newer than the game's prefab version 2");
        assertThat(catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "none", 0f, 0f, 0f)).problems())
                .containsExactly("prefabs/none.json: \"version\" is required (a whole number; current is 2)");
    }

    @Test
    void withEventsSharesPrefabsVersionAndMigrationsButNotTheBus() {
        assets.put("v1", "{ 'version': 1, 'components': { 'Health': { 'hp': 4 } } }".replace('\'', '"'));
        prefabs.setVersion(2);
        prefabs.addMigration(1, json -> {
            json.get("components").get("Health").get("hp").name = "max";
            return json;
        });
        DefaultEventBus quiet = new DefaultEventBus(false);
        List<EntitySpawned> other = new ArrayList<>();
        quiet.onGlobal(EntitySpawned.class, other::add);

        int e = prefabs.withEvents(quiet).spawn(world, "v1", 1f, 0f, 0f);

        assertThat(world.get(e, Health.class).max).isEqualTo(4);
        assertThat(other).containsExactly(new EntitySpawned(e, "v1"));
        assertThat(spawned).isEmpty();
        prefabs.spawn(world, "v1", 0f, 0f, 0f);
        assertThat(spawned).hasSize(1);
        assertThat(other).hasSize(1);
        assertThatThrownBy(() -> prefabs.withEvents(null)).isInstanceOf(NullPointerException.class)
                .hasMessageContaining("events");
    }

    @Test
    void keepRulesCoverEveryComponentAndEnum() {
        String rules = KeepRules.rules(registry, "TestComponents.Setup");

        assertThat(rules).contains("-keep class dev.ember3d.ecs.Transform {\n    <init>();\n    <fields>;\n}")
                .contains("-keep class dev.ember3d.data.TestComponents$Kitchen {")
                .contains("-keep class dev.ember3d.data.TestComponents$Coin {")
                .contains("-keep enum dev.ember3d.data.TestComponents$Mode { *; }")
                .contains("-keepnames class * extends dev.ember3d.ecs.EntitySystem\n")
                .contains("-keepnames class * extends dev.ember3d.app.Scene\n")
                .contains("-keepattributes Signature\n-keep class com.badlogic.gdx.utils.Array\n"
                        + "-keep class com.badlogic.gdx.utils.ObjectMap\n"
                        + "-keep class com.badlogic.gdx.graphics.Pixmap {\n    <init>(byte[], int, int);\n}\n"
                        + "-keep class net.mgsx.gltf.data.** { *; }\n");
        // plus ember.scene3d's LevelNode and SpawnPoint, which the engine registers itself (F3-021), and the glTF
        // loader's four (F3-052)
        assertThat(rules.split("-keep class", -1)).hasSize(registry.names().size() + 7);
        assertThat(rules).contains("-keep class dev.ember3d.scene3d.SpawnPoint {\n    <init>();\n    <fields>;\n}");
    }

    @Test
    void keepRulesMainWritesTheFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.io.File out = dir.resolve("gen/rules.pro").toFile();

        KeepRules.main(new String[] {TestComponents.Setup.class.getName(), out.getPath()});

        assertThat(out).content().contains("-keep class dev.ember3d.data.TestComponents$Walker");
        assertThatThrownBy(() -> KeepRules.main(new String[] {"java.lang.String", out.getPath()}))
                .hasMessageContaining("does not implement");
    }

    @Test
    void floatTolerance() {
        assets.put("f", "{ \"version\": 1, \"components\": { \"Kitchen\": { \"f\": 0.1 } } }");
        assertThat(world.get(prefabs.spawn(world, "f", 0f, 0f, 0f), Kitchen.class).f).isCloseTo(0.1f, within(1e-7f));
    }

    @Test
    void aHotReloadedPrefabIsUsedByLaterSpawnsAndABrokenOneKeepsTheOld() {
        assets.put("hero", "{ \"version\": 1, \"components\": { \"Health\": { \"max\": 3 } } }");
        int first = prefabs.spawn(world, "hero", 0f, 0f, 0f);

        assets.put("hero", "{ \"version\": 1, \"components\": { \"Health\": { \"max\": 7 } } }");
        assets.generation++;
        int second = prefabs.spawn(world, "hero", 0f, 0f, 0f);
        assertThat(world.get(second, Health.class).max).isEqualTo(7);
        assertThat(world.get(first, Health.class).max).as("spawned entities do not change").isEqualTo(3);

        assets.put("hero", "{ \"version\": 1, \"components\": { \"Ghost\": {} } }");
        assets.generation++;
        int third = prefabs.spawn(world, "hero", 0f, 0f, 0f);
        assertThat(world.get(third, Health.class).max).as("broken: the old one stays").isEqualTo(7);
    }

    @Test
    void cameraRigsComeFromJson() {
        assets.put("camera", """
                { "version": 1, "components": {
                  "TopDownCamera": { "distance": 16, "pitch": 60, "lookAhead": 2, "deadZone": [1, 0.5],
                    "bounds": { "x": -10, "y": -5, "width": 20, "height": 10 } },
                  "CameraShake": { "maxOffset": 0.25 } } }
                """);

        int e = prefabs.spawn(world, "camera", 0f, 0f, 0f);

        TopDownCamera rig = world.get(e, TopDownCamera.class);
        assertThat(rig.distance).isEqualTo(16f);
        assertThat(rig.pitch).isEqualTo(60f);
        assertThat(rig.lookAhead).isEqualTo(2f);
        assertThat(rig.deadZone).isEqualTo(new Vector2(1f, 0.5f));
        assertThat(rig.bounds).isEqualTo(new Rectangle(-10f, -5f, 20f, 10f));
        assertThat(world.get(e, CameraShake.class).maxOffset).isEqualTo(0.25f);
    }

    @Test
    void spawnDataGivesWhatSpawnGivesAndNothingWhenInvalid() {
        assets.put("thing", """
                { "version": 1, "components": { "Health": { "max": 4 },
                  "Transform": { "scale": [2, 2, 2] } } }
                """);
        JsonValue data = prefabs.data("thing");
        data.get("components").get("Health").get("max").set(9, null);

        int e = prefabs.spawnData(world, "edited", data, 1f, 2f, 3f);

        assertThat(world.get(e, Health.class).max).isEqualTo(9);
        assertThat(world.get(e, Transform.class).position).isEqualTo(new Vector3(1f, 2f, 3f));
        assertThat(world.get(e, Transform.class).scale).isEqualTo(new Vector3(2f, 2f, 2f));
        assertThat(spawned).containsExactly(new EntitySpawned(e, "edited"));
        int original = prefabs.spawn(world, "thing", 0f, 0f, 0f);
        assertThat(world.get(original, Health.class).max).as("data is a copy").isEqualTo(4);

        int count = world.entityCount();
        JsonValue wrong = new JsonReader().parse(
                "{\"version\": 1, \"components\": {\"Health\": {\"max\": \"x\"}, \"Nope\": {}}}");
        assertThat(catchThrowableOfType(PrefabException.class,
                () -> prefabs.spawnData(world, "wrong", wrong, 0f, 0f, 0f)).problems()).hasSize(2);
        assertThat(world.entityCount()).isEqualTo(count);
        assertThatThrownBy(() -> prefabs.spawnData(world, "wrong", null, 0f, 0f, 0f))
                .isInstanceOf(NullPointerException.class).hasMessage("data");
    }

    @Test
    void dataIsMigratedAndReadsAPrefabWithMistakes() {
        assets.put("v1", "{ \"version\": 1, \"components\": { \"Health\": { \"hp\": 4 }, \"Nope\": {} } }");
        prefabs.setVersion(2);
        prefabs.addMigration(1, json -> {
            json.get("components").get("Health").get("hp").name = "max";
            return json;
        });

        JsonValue data = prefabs.data("v1");

        assertThat(prefabs.version()).isEqualTo(2);
        assertThat(data.getInt("version")).isEqualTo(2);
        assertThat(data.get("components").get("Health").getInt("max")).isEqualTo(4);
        assertThat(data.get("components").has("Nope")).isTrue();
        assertThatThrownBy(() -> prefabs.data("none")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("none");
    }
}
