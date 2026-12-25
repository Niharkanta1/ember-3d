package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.nav.MeshObstacle;

/** Gates that slide into the floor, and what opens them: keys that are taken, switches that open them from afar. */
public final class Locks {

    public static final float REACH = 1.6f;

    /** The tags of the keys the player has and the switches that were turned. */
    public final ObjectSet<String> held = new ObjectSet<>();
    /** What the player was told last. */
    public String told = "";
    private final World world;
    public final IntArray gates = new IntArray();
    /** Keys and switches. */
    public final IntArray openers = new IntArray();
    private final Array<String> tags = new Array<>();
    private final Array<String> telling = new Array<>();

    public Locks(World world) {
        this.world = world;
    }

    /** @param lock the tag it needs, or null for a gate that opens by itself */
    public void addGate(int entity, String lock) {
        Door door = world.get(entity, Door.class);
        door = door == null ? world.add(entity, new Door()) : door;
        door.lock = lock;
        door.baseY = world.get(entity, Transform.class).position.y;
        gates.add(entity);
    }

    public void addKey(int entity, String tag) {
        openers.add(entity);
        tags.add(tag);
        telling.add(null);
    }

    public void addSwitch(int entity, String tag, String told) {
        openers.add(entity);
        tags.add(tag);
        telling.add(told);
    }

    /** Whether the player has not been at this key or switch yet. */
    public boolean waits(int opener) {
        return !held.contains(tags.get(opener));
    }

    /** Whether this gate is closed and what it needs is there. */
    public boolean opens(int gate) {
        Door door = world.isAlive(gates.get(gate)) ? world.get(gates.get(gate), Door.class) : null;
        return door != null && !door.open && (door.lock == null || held.contains(door.lock));
    }

    public void update(Vector3 player, float delta) {
        for (int i = 0; i < openers.size; i++) {
            if (waits(i) && near(player, world.get(openers.get(i), Transform.class).position)) {
                held.add(tags.get(i));
                told = telling.get(i) != null ? telling.get(i) : "You have the key";
                if (telling.get(i) == null) {
                    world.destroy(openers.get(i));
                }
            }
        }
        for (int i = 0; i < gates.size; i++) {
            if (world.isAlive(gates.get(i))) {
                move(gates.get(i), player, delta);
            }
        }
    }

    private void move(int gate, Vector3 player, float delta) {
        Transform t = world.get(gate, Transform.class);
        Door door = world.get(gate, Door.class);
        if (!door.open) {
            boolean unlocked = door.lock == null || held.contains(door.lock);
            boolean near = Math.abs(player.y - door.baseY) < 1.5f && Vector3.dst2(player.x, 0f, player.z,
                    t.position.x, 0f, t.position.z) < REACH * REACH;
            if (near && !unlocked) {
                told = "Locked";
            } else if (unlocked && (near || door.lock != null && door.lock.startsWith("switch."))) {
                door.open = true;
                world.remove(gate, MeshObstacle.class);   // guards may come through
            }
        }
        if (door.open && door.slide < door.travel) {
            door.slide = Math.min(door.travel, door.slide + door.speed * delta);
            t.position.y = door.baseY - door.slide;
            if (door.slide >= door.travel) {
                world.destroy(gate);   // or it would stand in the doorway of the storey below
            }
        }
    }

    private static boolean near(Vector3 a, Vector3 b) {
        return Math.abs(a.y - b.y) < 1.5f && Vector3.dst2(a.x, 0f, a.z, b.x, 0f, b.z) < REACH * REACH;
    }
}
