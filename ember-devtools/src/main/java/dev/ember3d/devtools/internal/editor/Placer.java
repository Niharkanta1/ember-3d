package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.debug.DebugOverlay;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a thing goes that should be somewhere (F3-169): it rests on surfaces, stops at others, slides along them and
 * snaps to their sides. Lives as long as one move, and knows no keys and no world.
 */
final class Placer {

    /** Sides, tops and middles this near to each other come into line. */
    static final float LINE = 0.1f;
    private static final float FURTHEST = 1000f;
    private static final float GROUND = 4f;   // times as large as what stands on it
    static final Color IN_THE_WAY = new Color(1f, 0.2f, 0.2f, 1f);
    private static final Color GUIDE = new Color(1f, 0.4f, 1f, 1f);
    private static final float PARALLEL = 0.9998f;

    /** A line that shows what a thing is in line with. */
    record Guide(Vector3 from, Vector3 to) {
    }

    /**
     * @param at where the thing's place goes
     * @param turn what it is turned by, seen from how it was at first
     * @param fits false when there is no room: it stays where it was
     */
    record Result(Vector3 at, Quaternion turn, List<Guide> guides, boolean fits) {
    }

    /**
     * @param step of the grid, 0 for none
     * @param near how near things snap to others, 0 for never
     * @param through goes through everything
     * @param lean stands as the ground does
     * @param toWall turns its back to walls
     */
    record Options(float step, float near, boolean through, boolean lean, boolean toWall) {
    }

    /** What a move is bound to: along an axis, or in the plane across it; {@link #FREE} for neither. */
    record Track(Vector3 axis, boolean plane) {

        static final Track FREE = new Track(null, false);

        boolean allows(Vector3 way) {
            return axis == null || (plane ? Math.abs(way.dot(axis)) < 0.02f : Math.abs(way.dot(axis)) > PARALLEL);
        }

        /** What of a direction can be gone; nothing on an axis, where there is no way round. */
        Vector3 within(Vector3 way) {
            Vector3 out = new Vector3(way);
            return axis == null ? out : plane ? out.mulAdd(axis, -out.dot(axis)) : out.setZero();
        }
    }

    private final SolidShape shape;
    private final Contacts contacts;
    private final Quaternion own;
    private final boolean copy;
    private Vector3 at;
    private Quaternion turned = new Quaternion();
    private Result last;

    /**
     * @param shape as it is at first
     * @param at where the thing is at first
     * @param own its turn at first
     * @param copy it stands in what it was copied from, and is to come out of it
     */
    Placer(SolidShape shape, Contacts contacts, Vector3 at, Quaternion own, boolean copy) {
        this.shape = shape;
        this.contacts = contacts;
        this.at = new Vector3(at);
        this.own = new Quaternion(own);
        this.copy = copy;
    }

    boolean hasShape() {
        return !shape.isEmpty();
    }

    Contacts contacts() {
        return contacts;
    }

    /** What the last call answered, or null. */
    Result last() {
        return last;
    }

    /** Back to how all was at first, or to an exact place. */
    void put(Vector3 place) {
        keep(place, new Quaternion(), List.of(), true);
    }

    /** The lines to what it is in line with, and the thing in red where there is no room for it. */
    void draw(DebugOverlay debug) {
        if (last == null) {
            return;
        }
        for (Guide guide : last.guides()) {
            debug.line(guide.from().x, guide.from().y, guide.from().z, guide.to().x, guide.to().y, guide.to().z,
                    GUIDE);
        }
        if (!last.fits()) {
            shape().draw(debug, last.at(), IN_THE_WAY);
        }
    }

    /** The shape as the last call left it. */
    SolidShape shape() {
        return shape.turned(turned);
    }

    /** Lays the thing against a surface: on a floor, at a wall, below a ceiling. */
    Result rest(Vector3 point, Vector3 normal, Options options) {
        Vector3 n = new Vector3(normal).nor();
        Quaternion turn = new Quaternion();
        if (options.toWall() && Math.abs(n.y) < 0.3f) {
            Vector3 flat = new Vector3(n.x, 0f, n.z).nor();
            turn.setFromAxisRad(Vector3.Y, (float) (Math.atan2(flat.x, flat.z) - facing()));
        } else if (options.lean() && n.y > 0.3f) {
            turn.setFromCross(Vector3.Y, n);
        }
        SolidShape now = shape.turned(turn);
        BoundingBox size = now.bounds();
        Vector3 place = new Vector3(point);
        if (!new BoundingBox(size.min.cpy().sub(0.01f), size.max.cpy().add(0.01f)).contains(Vector3.Zero)) {
            place.sub(size.getCenter(new Vector3()));   // its own place is far from it: the middle is held then
        }
        if (options.step() > 0f) {
            place.set(Math.abs(n.x) < 0.5f ? snapped(place.x, options.step()) : place.x,
                    Math.abs(n.y) < 0.5f ? snapped(place.y, options.step()) : place.y,
                    Math.abs(n.z) < 0.5f ? snapped(place.z, options.step()) : place.z);
        }
        // On floors straight up, so that it stays under the pointer; else off the wall.
        Vector3 off = Math.abs(n.y) > 0.5f ? new Vector3(0f, Math.signum(n.y), 0f) : n;
        float lift = now.reach(new Vector3(n).scl(-1f)) - (place.dot(n) - point.dot(n));
        place.mulAdd(off, lift / off.dot(n));
        if (options.through()) {
            return keep(place, turn, List.of(), true);
        }
        Vector3 out = contacts.free(now, place, now.largest(), n);
        if (out == null) {
            last = new Result(new Vector3(at), new Quaternion(turned), List.of(), false);
            return last;
        }
        place.add(out);
        return snap(now, place, turn, new Track(n, true), options);
    }

    /** Where the thing's front, its +Z, looked at first: a yaw in radians. */
    private float facing() {
        Vector3 front = own.transform(new Vector3(0f, 0f, 1f));
        return (float) Math.atan2(front.x, front.z);
    }

    /** Takes the thing from where it is towards a place; it stops at what is between, and slides along it. */
    Result move(Vector3 wanted, Track track, Options options) {
        SolidShape now = shape();
        if (options.through()) {
            return keep(wanted, turned, List.of(), true);
        }
        Vector3 from = new Vector3(at);
        Vector3 way = new Vector3(wanted).sub(from);
        Vector3 place = new Vector3(from);
        List<Vector3> walls = new ArrayList<>();
        for (int i = 0; i < 5 && way.len2() > 1e-12f; i++) {
            Contacts.Touch touch = contacts.sweep(now, place, way);
            if (touch == null) {
                place.add(way);
                break;
            }
            place.mulAdd(way, touch.share());
            way.scl(1f - touch.share());
            Vector3 wall = track.within(touch.normal());
            if (wall.len2() < 1e-4f) {
                break;
            }
            walls.add(wall.nor());
            slide(way, walls);
        }
        if (copy && !way.isZero() && contacts.overlaps(now, place, Contacts.SKIN)
                && contacts.overlaps(now, from, Contacts.SKIN)) {
            Vector3 on = new Vector3(wanted).sub(from).nor();
            BoundingBox size = now.bounds();
            float far = 2f * Math.max(size.getWidth(), Math.max(size.getHeight(), size.getDepth()));
            double out = contacts.exit(now, place, on, far);
            if (out < far) {
                place.mulAdd(on, (float) out);
            }
        }
        return snap(now, place, turned, track, options);
    }

    /** Leaves of the way only what goes into none of the walls. */
    private static void slide(Vector3 way, List<Vector3> walls) {
        Vector3 wall = walls.get(walls.size() - 1);
        way.mulAdd(wall, -way.dot(wall));
        for (int i = 0; i < walls.size() - 1; i++) {
            Vector3 other = walls.get(i);
            if (way.dot(other) < -1e-6f) {   // into the one before: only along the edge between both
                Vector3 edge = new Vector3(wall).crs(other);
                if (edge.isZero(1e-6f)) {
                    way.setZero();
                    return;
                }
                edge.nor();
                way.set(edge.scl(way.dot(edge)));
                for (Vector3 each : walls) {
                    if (way.dot(each) < -1e-6f) {
                        way.setZero();
                        return;
                    }
                }
            }
        }
    }

    /**
     * From where the thing is along a direction to the next thing.
     *
     * @param both also the other way, whichever is nearer
     * @return null when nothing is there
     */
    Result push(Vector3 unit, boolean both) {
        SolidShape now = shape();
        Vector3 on = new Vector3(unit).scl(FURTHEST);
        Contacts.Touch there = contacts.sweep(now, at, on);
        if (both) {
            Contacts.Touch back = contacts.sweep(now, at, new Vector3(on).scl(-1f));
            if (back != null && (there == null || back.share() < there.share())) {
                there = back;
                on.scl(-1f);
            }
        }
        return there == null ? null : keep(new Vector3(at).mulAdd(on, there.share()), turned, List.of(), true);
    }

    /** Down onto what is below; one that stands in something is let down from half its height above. */
    Result fall() {
        SolidShape now = shape();
        Vector3 down = new Vector3(0f, -FURTHEST, 0f);
        Vector3 from = new Vector3(at);
        if (contacts.overlaps(now, from, 2f * Contacts.SKIN)) {
            from.y += now.bounds().getHeight() / 2f;
        }
        Contacts.Touch there = contacts.sweep(now, from, down);
        return there == null ? null : keep(from.mulAdd(down, there.share()), turned, List.of(), true);
    }

    // ---- Snapping ----

    private Result snap(SolidShape now, Vector3 place, Quaternion turn, Track track, Options options) {
        List<Guide> guides = new ArrayList<>();
        if (options.near() > 0f) {
            BoundingBox here = now.bounds();
            here.min.add(place);
            here.max.add(place);
            here.update();
            List<Contacts.Solid> others = contacts.around(here, options.near());
            if (!others.isEmpty()) {
                List<Vector3> done = new ArrayList<>();
                flush(now, place, track, options, done);
                inLine(now, place, track, others, done, guides);
            }
        }
        return keep(place, turn, guides, true);
    }

    /** Side to side, first where the gap is least. */
    private void flush(SolidShape now, Vector3 place, Track track, Options options, List<Vector3> done) {
        List<Vector3> ways = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Vector3 way = now.boxes().get(0).axis(i);
            if (track.allows(way)) {
                ways.add(way);
                ways.add(new Vector3(way).scl(-1f));
            }
        }
        if (track.axis() != null && !track.plane() && ways.isEmpty()) {
            ways.add(track.axis());
            ways.add(new Vector3(track.axis()).scl(-1f));
        }
        while (true) {
            Vector3 best = null;
            float least = Float.MAX_VALUE;
            for (Vector3 way : ways) {
                if (done.stream().anyMatch(d -> Math.abs(d.dot(way)) > 0.1f)) {
                    continue;
                }
                Contacts.Touch touch = contacts.sweep(now, place, new Vector3(way).scl(options.near()));
                if (touch != null && touch.normal().dot(way) < -0.999f && touch.share() * options.near() < least) {
                    least = touch.share() * options.near();
                    best = way;
                }
            }
            if (best == null) {
                return;
            }
            place.mulAdd(best, least);
            done.add(best);
        }
    }

    /** Front with front, top with top, middle with middle. */
    private void inLine(SolidShape now, Vector3 place, Track track, List<Contacts.Solid> others, List<Vector3> done,
            List<Guide> guides) {
        SolidShape.Box main = now.boxes().get(0);
        BoundingBox size = now.bounds();
        for (int i = 0; i < 3; i++) {
            Vector3 a = main.axis(i);
            if (!track.allows(a) || done.stream().anyMatch(d -> Math.abs(d.dot(a)) > 0.1f)) {
                continue;
            }
            float high = now.reach(a);
            float low = -now.reach(new Vector3(a).scl(-1f));
            float least = LINE;
            Guide guide = null;
            for (Contacts.Solid solid : others) {
                SolidShape.Box other = SolidShape.Box.of(solid.box(), solid.pose(), Vector3.Zero);
                if (Math.abs(other.x().dot(a)) < PARALLEL && Math.abs(other.y().dot(a)) < PARALLEL
                        && Math.abs(other.z().dot(a)) < PARALLEL) {
                    continue;
                }
                if (other.reach(a) > GROUND * main.reach(a)
                        && solid.bounds().max.y < place.y + size.min.y + 2f * Contacts.SKIN) {
                    continue;   // the ground it stands on: its middle says nothing
                }
                float mine = place.dot(a);
                float middle = other.middle().dot(a);
                float reach = other.reach(a);
                float[][] pairs = {{mine + low, middle - reach}, {mine + high, middle + reach},
                    {mine + (low + high) / 2f, middle}};
                for (float[] pair : pairs) {
                    float by = pair[1] - pair[0];
                    if (Math.abs(by) < Math.abs(least) - 1e-4f) {
                        least = by;
                        Vector3 from = size.getCenter(new Vector3()).add(place);
                        guide = new Guide(from.mulAdd(a, pair[1] - from.dot(a)),
                                new Vector3(other.middle()).mulAdd(a, pair[1] - middle));
                    }
                }
            }
            if (guide != null && (Math.abs(least) < 1e-5f
                    || contacts.sweep(now, place, new Vector3(a).scl(least)) == null)) {
                place.mulAdd(a, least);
                for (Guide each : guides) {   // those found before go with the thing
                    each.from().mulAdd(a, least);
                }
                guides.add(guide);
                done.add(a);
            }
        }
    }

    private Result keep(Vector3 place, Quaternion turn, List<Guide> guides, boolean fits) {
        at = new Vector3(place);
        turned = new Quaternion(turn);
        last = new Result(new Vector3(place), new Quaternion(turn), guides, fits);
        return last;
    }

    private static float snapped(float value, float step) {
        return (float) (Math.round(value / (double) step) * (double) step);
    }
}
