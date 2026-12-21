package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.nav.NavCornerKind;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.render.Model;

/** Discs on the ground along the ways of the picked workers, with larger ones at their corners (F3-101). */
final class WayMarks {

    /** Discs there are for all ways; a way longer than is left ends early. */
    private static final int DOTS = 160;
    private static final int CORNERS = 48;
    private static final float APART = 1.2f;
    private static final float LIFT = 0.06f;

    private final World world;
    private final LevelFloors floors;
    private final IntArray dots = new IntArray();
    private final IntArray corners = new IntArray();
    private int usedDots;
    private int usedCorners;
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    WayMarks(World world, LevelFloors floors) {
        this.world = world;
        this.floors = floors;
        make(dots, DOTS, "model.mark-way", 0.6f);
        make(corners, CORNERS, "model.mark-corner", 1.6f);
    }

    private void make(IntArray out, int count, String model, float size) {
        for (int i = 0; i < count; i++) {
            int e = world.create();
            world.add(e, new Transform()).scale.set(size, 1f, size);
            Model drawn = world.add(e, new Model(model));
            drawn.visible = false;
            drawn.instanced = true;
            out.add(e);
        }
    }

    /** Begins to lay all ways anew. */
    void begin() {
        usedDots = 0;
        usedCorners = 0;
    }

    /** Lays a way. */
    void lay(NavMeshPath path) {
        for (int i = 0; i < path.size(); i++) {
            path.corner(i, b);
            put(corners, usedCorners++, b.x, floors.near(b.x, b.z, b.y, 0.6f), b.z);
            if (i > 0) {
                boolean link = path.kind(i) != NavCornerKind.WALK && path.kind(i - 1) != NavCornerKind.WALK;
                float length = a.dst(b);
                for (float d = APART; d < length; d += APART) {
                    float x = a.x + (b.x - a.x) * d / length;
                    float y = a.y + (b.y - a.y) * d / length;
                    float z = a.z + (b.z - a.z) * d / length;
                    put(dots, usedDots++, x, link ? y : floors.near(x, z, y, 1.5f), z);
                }
            }
            a.set(b);
        }
    }

    private void put(IntArray marks, int index, float x, float y, float z) {
        if (index < marks.size) {
            world.get(marks.get(index), Transform.class).teleport(x, y + LIFT, z);
        }
    }

    /** Hides what is left over. */
    void end() {
        show(dots, usedDots);
        show(corners, usedCorners);
    }

    private void show(IntArray marks, int used) {
        for (int i = 0; i < marks.size; i++) {
            world.get(marks.get(i), Model.class).visible = i < used;
        }
    }

    /** Corners shown now. */
    int corners() {
        return Math.min(usedCorners, corners.size);
    }
}
