package dev.ember3d.demo.ground;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.physics.PhysicsFootprints;
import dev.ember3d.kit.physics.PhysicsGround;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.CoverPlanner;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PrefabScatterSpawner;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.Scatterer;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.scene3d.RoomGrid;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The demo's scattered props come to rest where they were set (F3-079 criterion 4), without a window. */
class ScatterRestTest {

    private final GdxAssets assets;
    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(1f / 60f);
    private final Physics physics;
    private final PrefabLibrary prefabs;

    ScatterRestTest() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8), "demo"),
                path -> Gdx.files.local(path.startsWith("assets/") ? path : "assets/" + path));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new GroundDemoComponents().register(registry);
        physics = new Physics(world, assets, events);
        world.addSystem(new PhysicsSystem(world, physics));
        prefabs = new PrefabLibrary(registry, assets, events);
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @AfterEach
    void close() {
        world.clear();
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    @Test
    void ninetyFivePercentSleepWithinThreeSecondsAndNoneMovesHalfAMetre() {
        long seed = 7L;
        Themes themes = Themes.load(assets, "theme.");
        SectorGenerator generator = new SectorGenerator(
                ProcgenRules.parse(assets.get("world.rules", JsonValue.class), "world/rules.json"),
                AreaModules.parse(assets.get("world.areas", JsonValue.class), "world/areas.json"));
        PhysicsFootprints footprints = new PhysicsFootprints(prefabs);
        GroundBuilder builder = new GroundBuilder(assets, new GroundRule(seed, themes), new Ground(),
                new PhysicsGround(physics), "material.ground");
        PrefabScatterSpawner spawner = new PrefabScatterSpawner(prefabs, footprints, (table, s) -> "prefab.supply");
        builder.setScattering(new Scatterer(footprints), spawner);
        builder.setCover(new CoverPlanner(footprints), spawner);   // trunks among the props (F3-080)
        IntArray out = new IntArray();
        for (int sx = 0; sx <= 1; sx++) {
            SectorLayout layout = generator.generate(seed, sx, 0);
            for (int r = 0; r < layout.roomCount(); r++) {
                SectorLayout.Room room = layout.room(r);
                builder.buildRoom(world, layout, room, RoomGrid.placement(layout.worldCellX(room),
                        layout.worldCellZ(room), room.turns(), GroundRule.CELL_SIZE, new Matrix4()), out);
            }
        }
        int trunks = 0;
        List<Integer> props = new ArrayList<>();
        List<Vector3> start = new ArrayList<>();
        for (int i = 0; i < out.size; i++) {
            int e = out.get(i);
            RigidBody body = world.has(e, RigidBody.class) ? world.get(e, RigidBody.class) : null;
            trunks += body != null && body.type == RigidBody.Type.STATIC
                    && world.get(e, Transform.class).position.y > -50f && !world.has(e, Model.class) ? 1 : 0;
            if (body != null && body.type == RigidBody.Type.DYNAMIC) {
                props.add(e);
                start.add(new Vector3(world.get(e, Transform.class).position));
            }
        }
        assertThat(props).as("scattered props").hasSizeGreaterThan(100);
        assertThat(trunks).as("tree trunks").isGreaterThan(20);

        for (int i = 0; i < 180; i++) {
            step();
        }

        int asleep = 0;
        float most = 0f;
        String worst = "";
        for (int i = 0; i < props.size(); i++) {
            int e = props.get(i);
            asleep += physics.isAwake(e) ? 0 : 1;
            float moved = world.get(e, Transform.class).position.dst(start.get(i));
            if (moved > most) {
                most = moved;
                worst = world.name(e) + " from " + start.get(i);
            }
        }
        System.out.printf("ScatterRestTest: %d props among %d trunks, %d asleep, the most moved %.3f m (%s)%n",
                props.size(), trunks, asleep, most, worst);
        assertThat(asleep).as("props asleep after 3 s").isGreaterThanOrEqualTo((int) Math.ceil(props.size() * 0.95));
        assertThat(most).as("the most a prop moved: " + worst).isLessThanOrEqualTo(0.5f);
    }
}
