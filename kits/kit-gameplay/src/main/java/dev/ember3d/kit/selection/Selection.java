package dev.ember3d.kit.selection;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * The units a player has chosen (F3-145), all of one team, with ten groups to come back to. The first is the one of the
 * highest priority. Who dies or is gone leaves by itself.
 */
@PublicApi
public final class Selection {

    private static final int GROUPS = 10;

    private final World world;
    private final EventBus events;
    private final int team;
    private final Family family;
    private final Array<EntityRef> chosen = new Array<>();
    private final IntArray units = new IntArray();
    private final IntArray found = new IntArray();
    @SuppressWarnings("unchecked")
    private final Array<EntityRef>[] groups = new Array[GROUPS];
    private final Vector3 at = new Vector3();

    public Selection(World world, EventBus events, int team) {
        this.world = Objects.requireNonNull(world, "world");
        this.events = Objects.requireNonNull(events, "events");
        this.team = team;
        family = world.family(Selectable.class, dev.ember3d.ecs.Transform.class);
        for (int i = 0; i < GROUPS; i++) {
            groups[i] = new Array<>();
        }
    }

    public int team() {
        return team;
    }

    /**
     * The nearest thing the ray meets, of any team, or {@code World.NONE}.
     *
     * @param slack metres added to each radius, so that a finger need not be exact
     */
    public int pick(Ray ray, float slack) {
        return pick(ray, slack, false);
    }

    private int pick(Ray ray, float slack, boolean mine) {
        int best = World.NONE;
        float nearest = Float.MAX_VALUE;
        IntArray all = family.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (!clickable(e, mine)) {
                continue;
            }
            Selectable s = world.get(e, Selectable.class);
            world.transforms().getWorldPosition(e, at);
            float d = cylinder(ray, at, s.radius + slack, s.height + slack);
            if (d < nearest) {
                nearest = d;
                best = e;
            }
        }
        return best;
    }

    /** Chooses the one of the own team that is seen in front; without {@code add} a click beside all empties it. */
    public boolean click(Ray ray, boolean add) {
        return click(ray, add, 0f);
    }

    /** As {@link #click(Ray, boolean)}, with {@code slack} as in {@link #pick}. With {@code add}, one chosen leaves. */
    public boolean click(Ray ray, boolean add, float slack) {
        int e = pick(ray, slack, true);
        if (!add) {
            set(e);
        } else if (e != World.NONE) {
            prune();
            int i = units.indexOf(e);
            if (i >= 0) {
                units.removeIndex(i);
            } else {
                units.add(e);
            }
            changed();
        }
        return e != World.NONE;
    }

    /** Chooses all of the kind clicked that are in the picture. */
    public int clickKind(Ray ray, Camera camera, boolean add, float slack) {
        int e = pick(ray, slack, true);
        if (e == World.NONE) {
            return 0;
        }
        String kind = world.get(e, Selectable.class).kind;
        found.clear();
        IntArray all = family.entities();
        for (int i = 0; i < all.size; i++) {
            int o = all.get(i);
            if (clickable(o, true) && world.get(o, Selectable.class).kind.equals(kind) && seen(o, camera, null)) {
                found.add(o);
            }
        }
        return take(add);
    }

    /**
     * Chooses those whose middle is in a frame on the screen; buildings only if nothing else is in it.
     *
     * @param screen in shares of the window, 0 to 1, y down
     * @return how many were in it
     */
    public int frame(Camera camera, Rectangle screen, boolean add) {
        found.clear();
        boolean units = false;
        IntArray all = family.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (clickable(e, true) && seen(e, camera, screen)) {
                found.add(e);
                units |= world.get(e, Selectable.class).priority > 0;
            }
        }
        for (int i = found.size - 1; units && i >= 0; i--) {
            if (world.get(found.get(i), Selectable.class).priority <= 0) {
                found.removeIndex(i);
            }
        }
        return take(add);
    }

    private int take(boolean add) {
        prune();
        if (!add) {
            units.clear();
        }
        for (int i = 0; i < found.size; i++) {
            if (!units.contains(found.get(i))) {
                units.add(found.get(i));
            }
        }
        changed();
        return found.size;
    }

    /** Chooses one, or none with {@code World.NONE}. */
    public void set(int entity) {
        units.clear();
        if (entity != World.NONE) {
            units.add(entity);
        }
        changed();
    }

    /** Chooses these. */
    public void set(IntArray entities) {
        found.clear();
        found.addAll(entities);
        take(false);
    }

    public void clear() {
        set(World.NONE);
    }

    /** Keeps the chosen ones as group 0 to 9. */
    public void saveGroup(int number) {
        prune();
        groups[number].clear();
        groups[number].addAll(chosen);
    }

    /** Chooses a group again, those of it who live. */
    public void loadGroup(int number) {
        units.clear();
        for (EntityRef ref : groups[number]) {
            int e = ref.entity(world);
            if (e != World.NONE) {
                units.add(e);
            }
        }
        changed();
    }

    /** How many are chosen and alive. */
    public int size() {
        prune();
        return units.size;
    }

    /** One of them; call {@link #size} first. */
    public int get(int index) {
        return units.get(index);
    }

    /** All of them now: a view that is only valid until the next call here, and must not be changed. */
    public IntArray units() {
        prune();
        return units;
    }

    /** The units as they are in {@link #units} become the selection: the highest priority first, then by number. */
    private void changed() {
        for (int i = 1; i < units.size; i++) {
            int e = units.get(i);
            int k = i - 1;
            while (k >= 0 && after(units.get(k), e)) {
                units.set(k + 1, units.get(k));
                k--;
            }
            units.set(k + 1, e);
        }
        chosen.clear();
        for (int i = 0; i < units.size; i++) {
            chosen.add(world.ref(units.get(i)));
        }
        events.publish(new SelectionChanged(this));
    }

    private boolean after(int a, int b) {
        int pa = world.get(a, Selectable.class).priority;
        int pb = world.get(b, Selectable.class).priority;
        return pa != pb ? pa < pb : a > b;
    }

    private void prune() {
        units.clear();
        int kept = 0;
        for (int i = 0; i < chosen.size; i++) {
            EntityRef ref = chosen.get(i);
            int e = ref.entity(world);
            if (e != World.NONE && !Orders.gone(world, e)) {
                chosen.set(kept++, ref);
                units.add(e);
            }
        }
        chosen.truncate(kept);
    }

    private boolean clickable(int e, boolean mine) {
        if (world.get(e, Selectable.class).hidden || Orders.gone(world, e)) {
            return false;
        }
        if (!mine) {
            return true;
        }
        Team t = world.get(e, Team.class);
        return (t == null ? 0 : t.id) == team;
    }

    private boolean seen(int e, Camera camera, Rectangle screen) {
        world.transforms().getWorldPosition(e, at);
        at.y += world.get(e, Selectable.class).height / 2f;
        float ahead = (at.x - camera.position.x) * camera.direction.x + (at.y - camera.position.y) * camera.direction.y
                + (at.z - camera.position.z) * camera.direction.z;
        if (ahead <= camera.near) {
            return false;
        }
        at.prj(camera.combined);
        float x = (at.x + 1f) / 2f;
        float y = (1f - at.y) / 2f;
        return screen == null ? x >= 0f && x <= 1f && y >= 0f && y <= 1f
                : x >= screen.x && x <= screen.x + screen.width && y >= screen.y && y <= screen.y + screen.height;
    }

    /** How far along the ray it meets an upright cylinder that stands at {@code foot}; the largest float for never. */
    static float cylinder(Ray ray, Vector3 foot, float radius, float height) {
        Vector3 o = ray.origin;
        Vector3 d = ray.direction;
        float ox = o.x - foot.x;
        float oz = o.z - foot.z;
        float best = Float.MAX_VALUE;
        if (Math.abs(d.y) > 1e-6f) {   // the top
            float t = (foot.y + height - o.y) / d.y;
            float x = ox + d.x * t;
            float z = oz + d.z * t;
            if (t >= 0f && x * x + z * z <= radius * radius) {
                best = t;
            }
        }
        float a = d.x * d.x + d.z * d.z;
        float b = ox * d.x + oz * d.z;
        float c = ox * ox + oz * oz - radius * radius;
        float root = b * b - a * c;
        if (a > 1e-9f && root >= 0f) {
            float t = (-b - (float) Math.sqrt(root)) / a;
            float y = o.y + d.y * t - foot.y;
            if (t >= 0f && y >= 0f && y <= height) {
                best = Math.min(best, t);
            }
        }
        return best;
    }
}
