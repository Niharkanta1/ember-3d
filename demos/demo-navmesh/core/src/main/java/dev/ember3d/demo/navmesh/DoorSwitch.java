package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.nav.NavMesh;

/**
 * The level's two doors (F3-101): they sink into the ground when opened, and the navmesh under them is switched on and
 * off at once with {@link NavMesh#setEnabled}. Each door {@code Door.<name>} has a hidden node
 * {@code Door.<name>.ground}, whose box is the door's place on the mesh.
 */
final class DoorSwitch {

    static final int YARD = 0;
    static final int HOUSE = 1;
    private static final String[] NAMES = {"Door.yard", "Door.house"};
    /** How near the player has to stand, metres. */
    private static final float REACH = 5f;
    private static final float SPEED = 5f;
    /** How far an open one goes down, metres. */
    private static final float DOWN = 2.4f;

    private final World world;
    private final NavMesh mesh;
    private final int[] entities = new int[NAMES.length];
    private final float[] height = new float[NAMES.length];
    private final boolean[] open = new boolean[NAMES.length];
    private final BoundingBox[] ground = new BoundingBox[NAMES.length];

    DoorSwitch(World world, TowerLevel tower) {
        this.world = world;
        mesh = tower.mesh;
        for (int i = 0; i < NAMES.length; i++) {
            entities[i] = tower.level.find(NAMES[i]);
            height[i] = world.get(entities[i], Transform.class).position.y;
            Transform t = world.get(tower.level.find(NAMES[i] + ".ground"), Transform.class);
            ground[i] = new BoundingBox(new Vector3(t.scale).scl(-0.5f).add(t.position),
                    new Vector3(t.scale).scl(0.5f).add(t.position));
        }
        set(YARD, true);
        set(HOUSE, false);
        update(1f);
    }

    int count() {
        return NAMES.length;
    }

    boolean isOpen(int door) {
        return open[door];
    }

    void set(int door, boolean open) {
        this.open[door] = open;
        mesh.setEnabled(ground[door], open);
    }

    /** Opens or closes the door the player stands at; false when there is none. */
    boolean use(Vector3 player) {
        int nearest = -1;
        float away = REACH * REACH;
        for (int i = 0; i < entities.length; i++) {
            Vector3 p = world.get(entities[i], Transform.class).position;
            float x = p.x - player.x;
            float z = p.z - player.z;
            if (x * x + z * z < away && Math.abs(player.y) < 1f) {
                away = x * x + z * z;
                nearest = i;
            }
        }
        if (nearest >= 0) {
            set(nearest, !open[nearest]);
        }
        return nearest >= 0;
    }

    /** Moves the doors, each frame. */
    void update(float delta) {
        for (int i = 0; i < entities.length; i++) {
            Vector3 p = world.get(entities[i], Transform.class).position;
            float to = open[i] ? height[i] - DOWN : height[i];
            p.y = p.y < to ? Math.min(to, p.y + SPEED * delta) : Math.max(to, p.y - SPEED * delta);
        }
    }
}
