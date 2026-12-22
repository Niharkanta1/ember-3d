package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The crypt of the Tiles demo turned into maps: they are the dungeons that the game builds (F3-112, criterion 1). */
class LayoutToMapTest {

    private static final String FOLDER = "../demos/demo-tiles/core/assets/";

    private final GdxAssets assets;

    LayoutToMapTest() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new Lwjgl3Files();
        Gdx.graphics = stub(Graphics.class);
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(Path.of(FOLDER + "manifest.json")), "demo"),
                path -> Gdx.files.local(path.startsWith(FOLDER) ? path : FOLDER + path));
        assets.loadGroup("global").finish();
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

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    private static List<String> made(TileMap map) {
        World world = new World(true);
        List<String> out = new ArrayList<>();
        map.place(world, null, null, (entity, name) -> out.add(name));
        map.update(Long.MAX_VALUE);
        map.release();
        return out;
    }

    @Test
    void theMapIsTheDungeonThatTheGameBuilds() {
        DungeonRules rules = DungeonRules.parse(assets.get("dungeon.crypt", JsonValue.class), "dungeon.crypt");
        DungeonGenerator generator = new DungeonGenerator(rules, new RoomModules(assets, 2f));
        DungeonBuilder builder = new DungeonBuilder(assets, new PrefabLibrary(new ComponentRegistry(), assets,
                new QuietEvents()));
        int byHand = 0;
        for (long seed = 0; seed < 12; seed++) {
            DungeonLayout layout = generator.generate(seed);
            List<String> problems = new ArrayList<>();
            TileMap played = builder.tiles(layout, null);
            TileMap written = TileMap.read(assets, "tilemap.x", new JsonReader().parse(TileMapDocument.text(
                    "tilemap.x", DungeonToMap.tiles(layout))), null, null, problems);
            assertThat(problems).isEmpty();
            for (int storey = 0; storey < layout.storeys(); storey++) {
                for (int z = 0; z < layout.depth(); z++) {
                    for (int x = 0; x < layout.width(); x++) {
                        assertThat(written.groupName(written.floor(x, z, storey)))
                                .isEqualTo(played.groupName(played.floor(x, z, storey)));
                        for (TileSide side : TileSide.values()) {
                            assertThat(written.groupName(written.wall(x, z, side, storey)))
                                    .isEqualTo(played.groupName(played.wall(x, z, side, storey)));
                        }
                    }
                }
            }
            assertThat(made(written)).containsExactlyInAnyOrderElementsOf(made(played));

            DungeonToMap maker = new DungeonToMap(layout, assets, 2f, 3f);
            MapDocument document = new MapDocument("map.x", maker.map("tilemap.x", "env.day"));
            MapFile map = MapFile.read("map.x", new JsonReader().parse(document.text().get()), problems);
            assertThat(problems).isEmpty();
            objects(layout, maker, map);
            for (DungeonLayout.Room room : layout.rooms()) {
                byHand += room.module() == null ? 0 : 1;
                byHand(room, maker, map);
            }
        }
        assertThat(byHand).as("rooms made by hand").isPositive();
    }

    private static void objects(DungeonLayout layout, DungeonToMap maker, MapFile map) {
        List<String> found = new ArrayList<>();
        for (MapFile.MapObject o : map.placed()) {
            if (o.prefab() != null && (o.parent() == null || !o.name().startsWith(o.parent() + "-"))) {
                found.add(o.prefab() + " " + place(o.position()));
            }
        }
        List<String> wanted = new ArrayList<>();
        for (DungeonLayout.Content c : layout.contents()) {
            wanted.add(c.prefab() + " " + place(middle(c.x(), c.z(), layout.room(c.room()).storey())));
        }
        for (DungeonLayout.Key k : layout.keys()) {
            wanted.add("prefab.key " + place(middle(k.x(), k.z(), layout.room(k.room()).storey())));
        }
        for (DungeonLayout.Door d : layout.doors()) {
            if (d.lock() != null) {
                wanted.add("prefab.gate " + place(middle(d.x(), d.z(), d.storey()).add(RoomGrid.stepX(d.side()), 0f,
                        RoomGrid.stepZ(d.side()))));
            }
        }
        assertThat(found).containsExactlyInAnyOrderElementsOf(wanted);
        DungeonLayout.Room start = layout.room(layout.start());
        assertThat(map.placed().stream().filter(o -> "player".equals(o.spawn())).toList()).singleElement()
                .satisfies(o -> assertThat(o.parent()).isEqualTo(maker.group(start)));
    }

    /** What stands in a room made by hand is where the level loader puts it. */
    private void byHand(DungeonLayout.Room room, DungeonToMap maker, MapFile map) {
        if (room.module() == null) {
            return;
        }
        Matrix4 pose = RoomGrid.placement(room.moduleX(), room.moduleZ(), room.turns(), 2f, new Matrix4());
        pose.val[Matrix4.M03] += 1f;
        pose.val[Matrix4.M13] += room.storey() * 3f;
        pose.val[Matrix4.M23] += 1f;
        MapFile own = MapFile.read(room.module().asset(), assets.get(room.module().asset(), JsonValue.class),
                new ArrayList<>());
        IntArray seen = new IntArray();
        for (MapFile.MapObject o : own.placed()) {
            if (o.prefab() == null && o.model() == null) {
                continue;
            }
            MapFile.MapObject copy = map.placed().stream()
                    .filter(each -> each.name().equals(maker.group(room) + "-" + o.name())).findFirst().orElseThrow();
            assertThat(place(copy.position())).isEqualTo(place(new Vector3(o.position()).mul(pose)));
            seen.add(1);
        }
        assertThat(seen.size).isEqualTo(3);
        assertThat(map.tiles()).anySatisfy(t -> {
            assertThat(t.map()).isEqualTo("tilemap.vault");
            assertThat(place(t.position())).isEqualTo(place(new Vector3(-1f, 0f, -1f).mul(pose)));
        });
    }

    private static Vector3 middle(int x, int z, int storey) {
        return new Vector3(x * 2f + 1f, storey * 3f, z * 2f + 1f);
    }

    private static String place(Vector3 at) {
        return Math.round(at.x * 100f) + " " + Math.round(at.y * 100f) + " " + Math.round(at.z * 100f);
    }
}
