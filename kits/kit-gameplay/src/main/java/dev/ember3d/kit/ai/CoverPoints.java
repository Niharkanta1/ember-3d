package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import java.util.Arrays;
import java.util.Objects;

/**
 * Places to hide behind something, and who has them (F3-130). They come from a {@link CoverFinder}, or from the game
 * with {@link #add}. One entity has a place until it {@link #leave}s it or dies.
 *
 * <pre>{@code
 * CoverPoints cover = new CoverPoints(world, new PhysicsSenses(physics), nav);
 * CoverFinder finder = new CoverFinder(cover);
 * finder.scan(middle, 30f);             // then finder.update(200) each frame
 * world.addSystem(new SquadSystem(world, cover));
 * }</pre>
 */
@PublicApi
public final class CoverPoints {

    /** Heights above the ground that have to be hidden, metres: of one who crouches, and of one who stands. */
    static final float[] LOW_PARTS = {0.25f, 0.95f};
    static final float[] HIGH_PARTS = {0.4f, 1.5f};
    /** The cover has to be within so many degrees of the way to the threat. */
    private static final float FACES = MathUtils.cosDeg(55f);
    /** Half as wide as who hides there, with some room for not standing exactly there. */
    private static final float SHOULDER = 0.3f;
    /** Along the cover it may stand this far from the place itself, metres. */
    private static final float SLIDE = 0.4f;
    private static final float SAME_GROUND = 0.35f;
    private static final float NEAR_THREAT = 20f;
    private static final float SEEN_WAY = 6f;
    private static final float OTHER_SIDE = 9f;

    /** Rays in a step at most, for all that look for cover or watch theirs. */
    public int raysPerStep = 24;
    /** Layers that hide. */
    public int mask = ~0;

    final SenseQueries sight;
    final NavBackend nav;
    private final World world;
    private int used;

    private int count;
    private float[] x = new float[16];
    private float[] y = new float[16];
    private float[] z = new float[16];
    private float[] faceX = new float[16];
    private float[] faceZ = new float[16];
    /** Which sides one can shoot from: 1 left, 2 right. */
    private int[] sides = new int[16];
    private CoverKind[] kind = new CoverKind[16];
    private int[] user = new int[16];
    private boolean[] found = new boolean[16];
    private float[] score = new float[16];
    /** How far along the cover its user stands from it, to the left. */
    private float[] slide = new float[16];

    private final Vector3 at = new Vector3();
    private final Vector3 to = new Vector3();
    private final Vector3 mine = new Vector3();
    private final Way way = new Way();

    public CoverPoints(World world, SenseQueries sight, NavBackend nav) {
        this.world = Objects.requireNonNull(world, "world");
        this.sight = Objects.requireNonNull(sight, "sight");
        this.nav = Objects.requireNonNull(nav, "nav");
    }

    /**
     * Adds a place.
     *
     * @param yaw the way to what hides, degrees; 0 is +Z
     * @return its number
     */
    public int add(Vector3 place, float yaw, CoverKind kind) {
        return add(place, MathUtils.sinDeg(yaw), MathUtils.cosDeg(yaw), kind, 3, false);
    }

    int add(Vector3 place, float toX, float toZ, CoverKind kind, int sides, boolean found) {
        if (count == x.length) {
            grow();
        }
        x[count] = place.x;
        y[count] = place.y;
        z[count] = place.z;
        faceX[count] = toX;
        faceZ[count] = toZ;
        this.kind[count] = Objects.requireNonNull(kind, "kind");
        this.sides[count] = sides;
        this.found[count] = found;
        user[count] = World.NONE;
        slide[count] = 0f;
        return count++;
    }

    private void grow() {
        int n = x.length * 2;
        x = Arrays.copyOf(x, n);
        y = Arrays.copyOf(y, n);
        z = Arrays.copyOf(z, n);
        faceX = Arrays.copyOf(faceX, n);
        faceZ = Arrays.copyOf(faceZ, n);
        sides = Arrays.copyOf(sides, n);
        kind = Arrays.copyOf(kind, n);
        user = Arrays.copyOf(user, n);
        found = Arrays.copyOf(found, n);
        score = Arrays.copyOf(score, n);
        slide = Arrays.copyOf(slide, n);
    }

    /** Forgets every place. Who had one has none. */
    public void clear() {
        count = 0;
    }

    /** Forgets the places of a finder within a circle, but those that somebody has. */
    void forget(Vector3 around, float radius) {
        for (int i = 0; i < count; i++) {
            float dx = x[i] - around.x;
            float dz = z[i] - around.z;
            if (found[i] && user(i) == World.NONE && dx * dx + dz * dz <= radius * radius) {
                kind[i] = null;   // the numbers of the others stay
            }
        }
    }

    /** Whether a place is nearer to a point than this, on about its height. */
    boolean anyNear(Vector3 point, float metres) {
        for (int i = 0; i < count; i++) {
            if (kind[i] != null && Math.abs(y[i] - point.y) < 1.5f && flat2(i, point) < metres * metres) {
                return true;
            }
        }
        return false;
    }

    private float flat2(int i, Vector3 p) {
        float dx = x[i] - p.x;
        float dz = z[i] - p.z;
        return dx * dx + dz * dz;
    }

    /** One above the highest number of a place; some numbers may be out of use, see {@link #kind}. */
    public int size() {
        return count;
    }

    /** Null for a place that is gone. */
    public CoverKind kind(int point) {
        return kind[point];
    }

    public Vector3 place(int point, Vector3 out) {
        return out.set(x[point], y[point], z[point]);
    }

    /** The way to what hides, of length 1. */
    public Vector3 facing(int point, Vector3 out) {
        return out.set(faceX[point], 0f, faceZ[point]);
    }

    /** Who has it, or {@link World#NONE}. */
    public int user(int point) {
        int e = user[point];
        if (e != World.NONE) {
            Health h = world.isAlive(e) ? world.get(e, Health.class) : null;
            if (!world.isAlive(e) || h != null && h.dead) {
                user[point] = World.NONE;
            }
        }
        return user[point];
    }

    /** Gives back the place an entity has. */
    public void leave(int entity) {
        for (int i = 0; i < count; i++) {
            if (user[i] == entity) {
                user[i] = World.NONE;
            }
        }
    }

    /** A new step: rays may be cast again. {@link SquadSystem} calls it. */
    void step() {
        used = 0;
    }

    /** Whether there are rays left in this step; if not, ask in the next one. */
    public boolean mayLook() {
        return used < raysPerStep;
    }

    private boolean clear(Vector3 from, Vector3 to) {
        used++;
        return sight.clear(from, to, mask);
    }

    /**
     * Whether one who hides there is not seen from {@code eye}: legs, and both shoulders. Up to three rays.
     *
     * @param feet how high it stands there; a navigation's own heights may be some 20 cm off
     */
    public boolean hidden(int point, Vector3 eye, float feet) {
        return hidden(point, eye, feet, slide[point]);
    }

    private float placeX(int point, float slide) {
        return x[point] + faceZ[point] * slide;
    }

    private float placeZ(int point, float slide) {
        return z[point] - faceX[point] * slide;
    }

    private boolean hidden(int point, Vector3 eye, float feet, float slide) {
        float px = placeX(point, slide);
        float pz = placeZ(point, slide);
        float ground = Math.abs(y[point] - feet) < SAME_GROUND ? feet : y[point];
        float[] parts = kind[point] == CoverKind.LOW ? LOW_PARTS : HIGH_PARTS;
        float dx = eye.x - px;
        float dz = eye.z - pz;
        float away = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dz * dz));
        float sideX = dz / away * SHOULDER;
        float sideZ = -dx / away * SHOULDER;
        return !clear(eye, to.set(px + sideX, ground + parts[1], pz + sideZ))
                && !clear(eye, to.set(px - sideX, ground + parts[1], pz - sideZ))
                && !clear(eye, to.set(px, ground + parts[0], pz));
    }

    /**
     * Finds the best free place that hides an entity from a threat and that it can walk to, and gives it to it. The
     * place it had is free then. Casts rays and looks for a way: when something changes, not in each step.
     *
     * @param threat the eye of the one to hide from
     * @return false if there is none; it keeps the place it had
     */
    public boolean find(int entity, Vector3 threat, CoverWish wish, CoverSpot out) {
        world.transforms().getWorldPosition(entity, mine);
        for (int i = 0; i < count; i++) {
            score[i] = rate(i, entity, threat, wish);
        }
        int best = -1;
        float bestSlide = 0f;
        float least = Float.MAX_VALUE;
        for (int look = 0; look < wish.skip + wish.looks; look++) {
            int next = -1;
            for (int i = 0; i < count; i++) {
                if (score[i] < least && (next < 0 || score[i] < score[next])) {
                    next = i;
                }
            }
            if (next < 0) {
                break;
            }
            float s = score[next];
            score[next] = Float.MAX_VALUE;
            if (look < wish.skip) {
                continue;
            }
            float slid = slide(next, threat, wish.kind);
            if (Float.isNaN(slid) || !shootsFrom(next, threat, slid, null)) {
                continue;
            }
            at.set((mine.x + x[next]) / 2f, (mine.y + y[next]) / 2f + 1f, (mine.z + z[next]) / 2f);
            s += clear(threat, at) ? SEEN_WAY : 0f;
            if (s < least && nav.findWay(mine, at.set(placeX(next, slid), y[next], placeZ(next, slid)),
                    wish.kind, way) && !way.partial()) {
                least = s;
                best = next;
                bestSlide = slid;
            }
        }
        if (best < 0) {
            return false;
        }
        leave(entity);
        user[best] = entity;
        slide[best] = bestSlide;
        out.point = best;
        out.kind = kind[best];
        out.place.set(placeX(best, bestSlide), y[best], placeZ(best, bestSlide));
        shootsFrom(best, threat, bestSlide, out.peek);
        return true;
    }

    /** How far along the cover one is hidden: at the place itself, or a little to a side; NaN if nowhere. */
    private float slide(int i, Vector3 threat, int kind) {
        for (int side = 0; side < 3; side++) {
            float by = side == 0 ? 0f : side == 1 ? SLIDE : -SLIDE;
            if (hidden(i, threat, mine.y, by)) {
                at.set(placeX(i, by), y[i], placeZ(i, by));
                if (by == 0f || nav.nearestWalkable(at, kind, to) && Math.abs(to.x - at.x) < 0.15f
                        && Math.abs(to.z - at.z) < 0.15f) {
                    return by;
                }
            }
        }
        return Float.NaN;
    }

    /** Smaller is better; {@link Float#MAX_VALUE} is out of the question. */
    private float rate(int i, int entity, Vector3 threat, CoverWish wish) {
        if (kind[i] == null || i == wish.not || user(i) != World.NONE && user[i] != entity) {
            return Float.MAX_VALUE;
        }
        float walk = (float) Math.sqrt(flat2(i, mine)) + 2f * Math.abs(y[i] - mine.y);
        float dx = threat.x - x[i];
        float dz = threat.z - z[i];
        float away = (float) Math.sqrt(dx * dx + dz * dz);
        if (walk > wish.within || away < 1e-3f || (dx * faceX[i] + dz * faceZ[i]) / away < FACES) {
            return Float.MAX_VALUE;
        }
        float s = walk + 0.5f * Math.abs(away - wish.distance) + NEAR_THREAT * Math.max(0f, 1f - away / wish.least);
        if (wish.flank) {
            float mx = threat.x - mine.x;
            float mz = threat.z - mine.z;
            float m = (float) Math.sqrt(mx * mx + mz * mz);
            s += m > 1e-3f ? OTHER_SIDE * (1f + (mx * dx + mz * dz) / (m * away)) : 0f;
        }
        return s;
    }

    /** Whether one who comes out there sees the threat's eye; {@code peek} is then where to. */
    private boolean shootsFrom(int i, Vector3 threat, float slide, Vector3 peek) {
        if (kind[i] == CoverKind.LOW) {
            at.set(placeX(i, slide), y[i] + HIGH_PARTS[1], placeZ(i, slide));
            if (peek != null) {
                peek.set(at.x, y[i], at.z);
                return true;
            }
            return clear(threat, at);
        }
        for (int side = 1; side <= 2; side++) {
            if ((sides[i] & side) == 0) {
                continue;
            }
            float turn = side == 1 ? CoverFinder.SIDE : -CoverFinder.SIDE;
            at.set(x[i] + faceZ[i] * turn, y[i] + HIGH_PARTS[1], z[i] - faceX[i] * turn);
            if (clear(threat, at)) {
                if (peek != null) {
                    peek.set(at.x, y[i], at.z);
                }
                return true;
            }
        }
        return false;
    }
}
