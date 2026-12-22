package dev.ember3d.demo.tiles;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.nav.MeshObstacle;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelNode;
import java.util.ArrayList;
import java.util.List;

/**
 * The gates and keys of a map that the editor made from a dungeon (F3-112): what has a {@code lock} or a {@code key}.
 */
final class Gates {

    private static final float REACH = 1.6f;

    /** The tags of the keys the player has. */
    final List<String> held = new ArrayList<>();
    /** What the player was told last. */
    String told = "";
    private final World world;
    private final IntArray leaves = new IntArray();
    private final IntArray keys = new IntArray();
    private final List<String> tags = new ArrayList<>();

    Gates(World world, Level level) {
        this.world = world;
        IntArray all = level.entities();
        for (int i = 0; i < all.size; i++) {
            LevelNode node = world.get(all.get(i), LevelNode.class);
            JsonValue words = node == null ? null : new JsonReader().parse(node.properties);
            if (words != null && words.has("lock")) {
                Door door = world.get(all.get(i), Door.class);
                door = door == null ? world.add(all.get(i), new Door()) : door;
                door.lock = words.getString("lock");
                door.baseY = world.get(all.get(i), Transform.class).position.y;
                leaves.add(all.get(i));
            } else if (words != null && words.has("key")) {
                keys.add(all.get(i));
                tags.add(words.getString("key"));
            }
        }
    }

    /** Each frame: takes the keys and opens the gates near the player. */
    void update(Vector3 player, float delta) {
        for (int i = 0; i < keys.size; i++) {
            if (world.isAlive(keys.get(i)) && near(player, world.get(keys.get(i), Transform.class).position)) {
                held.add(tags.get(i));
                told = "You have " + tags.get(i);
                world.destroy(keys.get(i));
            }
        }
        for (int i = 0; i < leaves.size; i++) {
            String said = world.isAlive(leaves.get(i)) ? move(world, leaves.get(i), held, player, delta) : null;
            told = said == null ? told : said;
        }
    }

    /** Opens a gate if the player is near and has its key, and lets it slide; what the player is told, or null. */
    static String move(World world, int leaf, List<String> held, Vector3 player, float delta) {
        Transform t = world.get(leaf, Transform.class);
        Door door = world.get(leaf, Door.class);
        String said = null;
        if (!door.open && near(player, new Vector3(t.position.x, door.baseY, t.position.z))) {
            if (door.lock != null && !held.contains(door.lock)) {
                return "Locked: it needs " + door.lock;
            }
            door.open = true;
            said = "The gate opens";
            world.remove(leaf, MeshObstacle.class);   // guards may come through
        }
        if (door.open && door.slide < door.travel) {
            door.slide = Math.min(door.travel, door.slide + door.speed * delta);
            t.position.y = door.baseY - door.slide;
        }
        return said;
    }

    static boolean near(Vector3 a, Vector3 b) {
        return Math.abs(a.y - b.y) < 1.5f && Vector3.dst2(a.x, 0f, a.z, b.x, 0f, b.z) < REACH * REACH;
    }
}
