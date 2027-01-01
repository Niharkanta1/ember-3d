package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntFloatMap;
import com.badlogic.gdx.utils.IntIntMap;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.nav.NavTilesChanged;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Sees which props of generated ground are gone or have moved, and which tiles that changes (F3-179). */
final class WatchedProps {

    /** How far a prop goes before the ground is built again, metres. */
    static final float MOVED = 0.5f;
    /** Seconds between two builds of a tile, and between any two for props that move. */
    static final float PAUSE = 0.5f;
    /** Seconds in which every prop is looked at once. */
    private static final float ROUND = 0.2f;
    /** How near an object of a place was put to where its map says, metres. */
    private static final float SAME = 0.05f;

    /** A prop, and where the tiles are built with it. */
    static final class Prop {
        private final int entity;
        private final float putX;
        private final float putY;
        private final float putZ;
        /** 0 until it is known. */
        float radius;
        float x;
        float y;
        float z;
        boolean gone;

        Prop(GroundBuilder.Made made) {
            entity = made.entity();
            radius = made.object() == null ? 0f : made.object().radius();
            x = made.x();
            y = made.y();
            z = made.z();
            putX = x;
            putY = y;
            putZ = z;
        }
    }

    /** The props of one loaded area. */
    static final class Area {
        private AreaGround ground;
        private int version;
        final List<Prop> scattered = new ArrayList<>();
        final List<Prop> ofPlace = new ArrayList<>();
        /** The place's loose props in their map's order, once they are asked for; null for one without an entity. */
        List<Prop> loose;

        /** The prop that was put at a point of the place, or null; what it stands on may have the same x and z. */
        Prop placed(float x, float y, float z, float radius) {
            Prop best = null;
            for (Prop p : ofPlace) {
                if (p.radius == 0f && Math.abs(p.putX - x) < SAME && Math.abs(p.putZ - z) < SAME
                        && (best == null || Math.abs(p.putY - y) < Math.abs(best.putY - y))) {
                    best = p;
                }
            }
            if (best != null) {
                best.radius = radius;
            }
            return best;
        }
    }

    private final World world;
    private final Function<AreaGround, List<GroundBuilder.Made>> made;
    private final Ground ground;
    private final float tileSize;
    private final float reach;
    private final List<Area> areas = new ArrayList<>();
    private final IntIntMap changes = new IntIntMap();
    /** Tiles under what is gone, and under what has moved; who came first is built first. */
    private final IntArray opened = new IntArray();
    private final IntArray shifted = new IntArray();
    /** Seconds until a tile may be built again. */
    private final IntFloatMap resting = new IntFloatMap();
    private float shiftPause;
    private float share;
    private int next;

    /** @param reach how far past its circle a prop changes tiles, metres */
    WatchedProps(World world, Function<AreaGround, List<GroundBuilder.Made>> made, Ground ground, float tileSize,
            float reach) {
        this.world = world;
        this.made = made;
        this.ground = ground;
        this.tileSize = tileSize;
        this.reach = reach;
    }

    /** What a loaded area's tiles are built with; watched from now on. */
    Area of(AreaGround area) {
        int version = ground.versionAt(area.minX() + 1f, area.minZ() + 1f);
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i);
            if (a.ground == area && a.version == version) {
                return a;
            }
        }
        Area a = new Area();
        a.ground = area;
        a.version = version;
        for (GroundBuilder.Made m : made.apply(area)) {
            Prop p = new Prop(m);
            (m.object() == null ? a.ofPlace : a.scattered).add(p);
            look(p, false);
        }
        areas.add(a);
        return a;
    }

    /** How often a tile's props have changed. */
    int changes(int tileX, int tileZ) {
        return changes.get(NavTilesChanged.pack(tileX, tileZ), 0);
    }

    void update(float dt) {
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (ground.versionAt(a.ground.minX() + 1f, a.ground.minZ() + 1f) != a.version) {
                areas.remove(i);
            }
        }
        share += areas.size() * dt / ROUND;
        for (int n = Math.min((int) share, areas.size()); n > 0; n--) {
            next = (next + 1) % areas.size();
            Area a = areas.get(next);
            look(a.scattered);
            look(a.ofPlace);
        }
        share -= (int) share;

        for (IntFloatMap.Entries it = resting.entries(); it.hasNext; ) {
            IntFloatMap.Entry tile = it.next();
            if (tile.value <= dt) {
                it.remove();
            } else {
                resting.put(tile.key, tile.value - dt);
            }
        }
        shiftPause -= dt;
        for (int i = 0; i < opened.size; ) {
            if (!release(opened, i)) {
                i++;
            }
        }
        for (int i = 0; i < shifted.size && shiftPause <= 0f; i++) {
            if (release(shifted, i)) {
                shiftPause = PAUSE;
            }
        }
    }

    /** Has a tile of a queue built again, unless it was just now. */
    private boolean release(IntArray queue, int index) {
        int key = queue.get(index);
        if (resting.containsKey(key)) {
            return false;
        }
        opened.removeValue(key);
        shifted.removeValue(key);
        changes.getAndIncrement(key, 0, 1);
        resting.put(key, PAUSE);
        return true;
    }

    private void look(List<Prop> props) {
        for (int i = 0; i < props.size(); i++) {
            look(props.get(i), true);
        }
    }

    private void look(Prop p, boolean tell) {
        if (p.gone) {
            return;
        }
        Transform t = world.isAlive(p.entity) ? world.get(p.entity, Transform.class) : null;
        if (t == null) {
            p.gone = true;
            if (tell) {
                queue(p, opened);
            }
            return;
        }
        Vector3 at = t.position;
        if (at.dst2(p.x, p.y, p.z) > MOVED * MOVED) {
            if (tell) {
                queue(p, shifted);
            }
            p.x = at.x;
            p.y = at.y;
            p.z = at.z;
            if (tell) {
                queue(p, shifted);
            }
        }
    }

    /** The tile a prop is in comes first, then those it reaches into. */
    private void queue(Prop p, IntArray to) {
        if (p.radius <= 0f) {   // no obstacle
            return;
        }
        queue(MathUtils.floor(p.x / tileSize), MathUtils.floor(p.z / tileSize), to);
        float r = p.radius + reach;
        for (int z = MathUtils.floor((p.z - r) / tileSize); z <= MathUtils.floor((p.z + r) / tileSize); z++) {
            for (int x = MathUtils.floor((p.x - r) / tileSize); x <= MathUtils.floor((p.x + r) / tileSize); x++) {
                queue(x, z, to);
            }
        }
    }

    private static void queue(int tileX, int tileZ, IntArray to) {
        int key = NavTilesChanged.pack(tileX, tileZ);
        if (!to.contains(key)) {
            to.add(key);
        }
    }
}
