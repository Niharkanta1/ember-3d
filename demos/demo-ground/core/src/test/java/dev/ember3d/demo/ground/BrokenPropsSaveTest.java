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
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.physics.Breakable;
import dev.ember3d.kit.physics.PhysicsFootprints;
import dev.ember3d.kit.physics.PhysicsGround;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.physics.PropBreakSystem;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PrefabScatterSpawner;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.RoomUnloading;
import dev.ember3d.kit.procgen.Scatterer;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.RoomGrid;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Broken props of a visited area stay broken (F3-087 criterion 4): over an unload and load of its areas, and over a
 * save and load into a new world; the other props are back where they were placed. The demo's own data, without a
 * window.
 */
class BrokenPropsSaveTest {

    private static final long SEED = 7L;
    private static final int ROOMS = 3;

    private GdxAssets assets;
    private SectorLayout layout;

    /** One play session: a world with physics, health, breaking, the world state and the demo's areas. */
    private final class Session implements AutoCloseable {
        final World world = new World(true);
        final DefaultEventBus events = new DefaultEventBus(true);
        final TimeState time = new TimeState(1f / 60f);
        final WorldFlags flags = new WorldFlags(events);
        final WorldState state = new WorldState(world, events, flags);
        final Physics physics = new Physics(world, assets, events);
        final PropBreakSystem breaks;
        final GroundBuilder builder;
        final List<IntArray> rooms = new ArrayList<>();

        Session() {
            ComponentRegistry registry = new ComponentRegistry();
            new GroundDemoComponents().register(registry);
            PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
            HealthSystem health = new HealthSystem(world, events);
            world.addSystem(health);
            world.addSystem(new PhysicsSystem(world, physics));
            breaks = new PropBreakSystem(world, physics, prefabs, events, health, new PieceSettings());
            world.addSystem(breaks);
            Themes themes = Themes.load(assets, "theme.");
            PhysicsFootprints footprints = new PhysicsFootprints(prefabs);
            builder = new GroundBuilder(assets, new GroundRule(SEED, themes), new Ground(), new PhysicsGround(physics),
                    "material.ground");
            builder.setScattering(new Scatterer(footprints),
                    new PrefabScatterSpawner(prefabs, footprints, (table, s) -> "prefab.supply"));
        }

        /** Builds the first rooms of the sector and tells the world state, as the streamer does. */
        void load() {
            rooms.clear();
            for (int r = 0; r < ROOMS; r++) {
                SectorLayout.Room room = layout.room(r);
                IntArray out = new IntArray();
                builder.buildRoom(world, layout, room, RoomGrid.placement(layout.worldCellX(room),
                        layout.worldCellZ(room), room.turns(), GroundRule.CELL_SIZE, new Matrix4()), out);
                events.publish(new RoomLoaded(layout, r, out));
                rooms.add(out);
            }
        }

        void unload() {
            for (int r = 0; r < rooms.size(); r++) {
                IntArray entities = rooms.get(r);
                events.publish(new RoomUnloading(layout, r, entities));
                for (int i = 0; i < entities.size; i++) {
                    if (world.isAlive(entities.get(i))) {
                        world.destroy(entities.get(i));
                    }
                }
            }
        }

        void step() {
            events.beginFrame();
            world.runPhase(Phase.FIXED, time);
            events.flush();
            world.runPhase(Phase.UPDATE, time);
            events.flush();
        }

        /** Where every breakable prop of the rooms stands now, by room and index; null where none is alive. */
        List<Vector3[]> props() {
            List<Vector3[]> out = new ArrayList<>();
            for (IntArray entities : rooms) {
                Vector3[] at = new Vector3[entities.size];
                for (int i = 0; i < entities.size; i++) {
                    int e = entities.get(i);
                    if (world.isAlive(e) && world.has(e, Breakable.class)) {
                        at[i] = new Vector3(world.get(e, Transform.class).position);
                    }
                }
                out.add(at);
            }
            return out;
        }

        String save() {
            state.capture();
            SaveData slot = new SaveData();
            flags.save(slot);
            return slot.toJson();
        }

        @Override
        public void close() {
            breaks.dispose();
            world.clear();
            builder.dispose();   // frees its made ground models for the next session
        }
    }

    BrokenPropsSaveTest() throws Exception {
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
        SectorGenerator generator = new SectorGenerator(
                ProcgenRules.parse(assets.get("world.rules", JsonValue.class), "world/rules.json"),
                AreaModules.parse(assets.get("world.areas", JsonValue.class), "world/areas.json"));
        layout = generator.generate(SEED, 0, 0);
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
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    @Test
    void brokenPropsStayBrokenOverAnUnloadAndASaveAndTheOthersAreBackInPlace() {
        String json;
        List<Vector3[]> placed;
        List<int[]> broken = new ArrayList<>();
        try (Session a = new Session()) {
            a.load();
            placed = a.props();
            int count = 0;
            for (int r = 0; r < placed.size(); r++) {
                for (int i = 0; i < placed.get(r).length; i++) {
                    if (placed.get(r)[i] != null) {
                        count++;
                        if (count % 4 == 1) {   // every fourth prop breaks
                            a.breaks.breakProp(a.rooms.get(r).get(i));
                            broken.add(new int[] {r, i});
                        }
                    }
                }
            }
            assertThat(count).as("breakable props in the first rooms").isGreaterThan(8);
            a.step();
            assertThat(a.breaks.brokenCount()).isEqualTo(broken.size());

            a.unload();
            a.load();
            expect(a.props(), placed, broken, "after an unload and load");
            json = a.save();
            a.unload();
        }
        try (Session b = new Session()) {
            b.flags.load(SaveData.parse(json));
            b.load();
            expect(b.props(), placed, broken, "after a save and load");
            System.out.printf("BrokenPropsSaveTest: %d of the props of %d rooms broken, %d bytes saved%n",
                    broken.size(), ROOMS, json.length());
        }
    }

    private static void expect(List<Vector3[]> now, List<Vector3[]> placed, List<int[]> broken, String when) {
        int standing = 0;
        for (int r = 0; r < placed.size(); r++) {
            for (int i = 0; i < placed.get(r).length; i++) {
                if (placed.get(r)[i] == null) {
                    continue;
                }
                boolean wasBroken = false;
                for (int[] b : broken) {
                    wasBroken |= b[0] == r && b[1] == i;
                }
                if (wasBroken) {
                    assertThat(now.get(r)[i]).as(when + ": broken prop " + r + "/" + i).isNull();
                } else {
                    assertThat(now.get(r)[i]).as(when + ": prop " + r + "/" + i).isNotNull();
                    assertThat(now.get(r)[i].dst(placed.get(r)[i])).as(when + ": prop " + r + "/" + i + " in place")
                            .isLessThan(1e-3f);
                    standing++;
                }
            }
        }
        assertThat(standing).isGreaterThan(0);
    }
}
