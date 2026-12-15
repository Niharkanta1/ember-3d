package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.LevelRoomBuilder;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StreamSettings;
import dev.ember3d.kit.procgen.WorldStreamer;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.scene3d.RoomSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A map as a room of the world (F3-059): the game's own rules with one more module, made in the editor's format. */
class MapRoomSectorTest {

    private static final String DEN = "map.den";
    private GdxAssets assets;

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    @Test
    void aMapRoomIsPlacedJoinedAndStreamedLikeAGltfOne() {
        HeadlessRun.assets();   // libGDX headless
        String manifest = Gdx.files.local("assets/manifest.json").readString("UTF-8").replaceFirst("\"assets\": *\\[",
                "\"assets\": [ {\"id\": \"map.den\", \"path\": \"maps/den.map.json\", \"type\": \"json\","
                        + " \"group\": \"global\"},");
        assets = new GdxAssets(AssetManifest.parse(manifest, "manifest with the den"), path ->
                path.equals("maps/den.map.json") ? Gdx.files.classpath(path) : Gdx.files.local("assets/" + path));
        assets.loadGroup("global").finish();
        JsonValue json = assets.get("world.rules", JsonValue.class);
        json = new JsonReader().parse(json.toString());
        json.get("modules").addChild(new JsonValue(DEN));
        ProcgenRules rules = ProcgenRules.parse(json, "rules with the den");
        SectorGenerator generator = new SectorGenerator(rules, new RoomModules(assets, ShooterGame.CELL));

        SectorLayout layout = generator.generate(7, 0, 0);
        int dens = 0;
        boolean joined = false;
        boolean mixed = false;
        for (int i = 0; i < layout.roomCount(); i++) {
            dens += isDen(layout, i) ? 1 : 0;
        }
        for (SectorLayout.Connection c : layout.connections()) {
            joined |= isDen(layout, c.roomA()) || isDen(layout, c.roomB());
            mixed |= isDen(layout, c.roomA()) != isDen(layout, c.roomB());
        }
        assertThat(dens).isBetween(1, layout.roomCount() - 1);
        assertThat(joined).isTrue();
        assertThat(mixed).as("joined to a glTF room").isTrue();

        World world = new World(false);
        DefaultEventBus events = new DefaultEventBus(true);
        ComponentRegistry registry = new ComponentRegistry();
        new ShooterComponents().register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
        WorldStreamer streamer = new WorldStreamer(world, events, generator, 7,
                new LevelRoomBuilder(new LevelLoader(assets, prefabs), prefabs, rules),
                StreamSettings.defaults(ShooterGame.CELL));
        int[] checked = new int[1];
        events.on(RoomLoaded.class, e -> {
            if (isDen(e.layout(), e.room())) {
                check(world, e.layout(), e.layout().room(e.room()), e.entities());
                checked[0]++;
            }
        });
        for (int i = 0; i < layout.roomCount(); i++) {
            SectorLayout.Room room = layout.room(i);
            streamer.prime(layout.worldCellX(room) * ShooterGame.CELL, layout.worldCellZ(room) * ShooterGame.CELL);
            events.flush();
        }
        assertThat(checked[0]).isGreaterThanOrEqualTo(dens);
    }

    private static boolean isDen(SectorLayout layout, int room) {
        return layout.room(room).module().asset().equals(DEN);
    }

    /** The room's objects are where its cell and turn put them. */
    private static void check(World world, SectorLayout layout, SectorLayout.Room room, IntArray entities) {
        Matrix4 placement = RoomGrid.placement(layout.worldCellX(room), layout.worldCellZ(room), room.turns(),
                ShooterGame.CELL, new Matrix4());
        Vector3 expected = new Vector3();
        int found = 0;
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            LevelNode node = world.isAlive(e) ? world.get(e, LevelNode.class) : null;
            if (node == null) {
                continue;
            }
            Vector3 at = world.get(e, Transform.class).position;
            switch (node.node) {
                case "crate-1" -> {
                    assertThat(at.dst(expected.set(3f, 0f, 4f).mul(placement))).isLessThan(1e-3f);
                    found++;
                }
                case "spawner-1" -> {
                    assertThat(at.dst(expected.set(-3f, 0f, 3f).mul(placement))).isLessThan(1e-3f);
                    assertThat(world.get(e, Spawner.class).prefab).isEqualTo("prefab.shooter");
                    found++;
                }
                case "door-1" -> {
                    RoomSocket socket = room.module().socket(0);
                    RoomGrid.socketPose(socket, layout.worldCellX(room), layout.worldCellZ(room), room.turns(),
                            ShooterGame.CELL, expected);
                    assertThat(at.dst(expected)).isLessThan(1e-3f);
                    found++;
                }
                default -> { }
            }
        }
        assertThat(found).as("crate, spawner and socket of room " + room.index()).isEqualTo(3);
    }
}
