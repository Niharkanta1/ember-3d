package dev.ember3d.demo.levels;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.procgen.DungeonBuild;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonFile;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.nav.NavInput;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.tiles.TileMap;
import java.util.ArrayList;
import java.util.List;

/** A crypt that is thrown while playing, from the rules made in the editor and a seed. */
final class CryptPlay extends LevelPlay {

    final DungeonLayout layout;
    final DungeonBuild build;
    private final IntArray some = new IntArray();

    /** The dungeon of a seed; without one what the editor shows: the drawn layout, or that of its seed. */
    static DungeonLayout layout(Assets assets, String id, Long seed) {
        JsonValue file = assets.get(id, JsonValue.class);
        DungeonGenerator generator = new DungeonGenerator(DungeonRules.parse(file, id), new RoomModules(assets, 2f));
        if (seed != null) {
            return generator.generate(seed);
        }
        return file.has("layout") ? DungeonFile.read(generator, file.get("layout"))
                : generator.generate(file.has("editor") ? file.get("editor").getLong("seed", 1L) : 1L);
    }

    CryptPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, DungeonLayout layout) {
        super(world, assets, prefabs, events, walker());
        this.layout = layout;
        build = new DungeonBuilder(assets, prefabs).begin(world, layout, null);
    }

    @Override
    protected boolean build(long deadline) {
        if (!build.step(deadline)) {
            return false;
        }
        NavInput all = new NavInput();
        source.add(build.tiles(), all);
        for (Level level : build.levels()) {
            source.add(level, all);
        }
        source.setTiling(settings, null);
        for (int i = 0; i < layout.contents().size(); i++) {
            int entity = build.contentEntity(i);
            if (entity != World.NONE && world.has(entity, Brain.class)) {
                guards.add(entity);
            }
        }
        for (int i = 0; i < layout.keys().size(); i++) {
            locks.addKey(build.keyEntity(i), layout.keys().get(i).tag());
        }
        for (DungeonLayout.Door each : layout.doors()) {
            if (world.isAlive(build.door(each))) {
                locks.addGate(build.door(each), each.lock());
            }
        }
        build.middle(layout.start(), start).y += 0.05f;
        build.middle(build.room("boss"), goal);
        goalTold = "You have found the boss's room";
        float cell = build.tiles().cellSize();
        stream(new BoundingBox(new Vector3(-1f, -2f, -1f), new Vector3(layout.width() * cell + 1f, layout.storeys()
                * build.tiles().storeyHeight() + 1f, layout.depth() * cell + 1f)), layout.width() * cell * 2f);
        return true;
    }

    @Override
    protected Vector3[] round() {
        List<Vector3> out = new ArrayList<>();
        for (DungeonLayout.Room room : layout.rooms()) {
            if (room.role().equals(layout.rules().fill())) {
                out.add(build.middle(room.index(), new Vector3()));
            }
        }
        return out.toArray(new Vector3[0]);
    }

    @Override
    TileMap tiles() {
        return build.tiles();
    }

    @Override
    void showUpTo(int storey) {
        for (int s = 0; s < layout.storeys(); s++) {
            some.clear();
            build.entities(s, some);
            for (int i = 0; i < some.size; i++) {
                show(some.get(i), s <= storey);
            }
        }
        for (int i = 0; i < guards.size; i++) {
            show(guards.get(i), world.isAlive(guards.get(i))
                    && build.tiles().storey(at(guards.get(i)).y + 0.5f) <= storey);
        }
    }
}
