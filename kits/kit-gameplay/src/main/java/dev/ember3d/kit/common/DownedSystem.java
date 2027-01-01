package dev.ember3d.kit.common;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/**
 * Going down and being helped up (F3-182), in {@code FIXED}; see {@link Downed}. Add it before the systems that move
 * and fire, so that who lies does neither. Sends {@link WentDown}, {@link StoodUp} and {@link HelpTooLate}.
 *
 * <pre>{@code
 * world.add(hero, new Downed());              // 20 s, 3 s, a third of the health
 * world.addSystem(new DownedSystem(world, events));
 * events.on(WentDown.class, e -> lost = DownedSystem.standing(world, heroes) == 0);
 * }</pre>
 */
@PublicApi
public final class DownedSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.common");
    /** Slower than this, in m/s, somebody stands still. */
    private static final float STILL = 0.4f;

    private final EventBus events;
    private final Vector3 at = new Vector3();
    private final Vector3 other = new Vector3();
    private float step = 1f / 60f;
    private boolean warned;

    public DownedSystem(World world, EventBus events) {
        super(Phase.FIXED, world.family(Downed.class, Transform.class));
        this.events = Objects.requireNonNull(events, "events");
        events.on(Died.class, e -> down(e.entity()));
    }

    /** How many of these stand: alive, with health, and not down. */
    public static int standing(World world, IntArray entities) {
        int count = 0;
        for (int i = 0; i < entities.size; i++) {
            count += stands(world, entities.get(i)) ? 1 : 0;
        }
        return count;
    }

    private static boolean stands(World world, int entity) {
        if (!world.isAlive(entity)) {
            return false;
        }
        Downed d = world.get(entity, Downed.class);
        Health h = world.get(entity, Health.class);
        return (d == null || !d.down) && (h == null || !h.dead);
    }

    private void down(int entity) {
        Downed d = world().isAlive(entity) ? world().get(entity, Downed.class) : null;
        if (d == null || d.down) {
            return;
        }
        d.down = true;
        d.left = d.seconds;
        d.helped = 0f;
        d.helper = World.NONE;
        events.publish(new WentDown(entity));
    }

    /**
     * Lets somebody stand up at once, also when it is too late for help: at the start of a round, or by a game's own
     * means.
     *
     * @param health the share of the full health, at least 1 point
     */
    public void standUp(int entity, float health) {
        Downed d = world().isAlive(entity) ? world().get(entity, Downed.class) : null;
        if (d != null && d.down) {
            standUp(entity, d, health, World.NONE);
        }
    }

    private void standUp(int entity, Downed d, float share, int helper) {
        Health h = world().get(entity, Health.class);
        if (h != null) {
            h.dead = false;
            h.current = Math.max(1, Math.min(h.max, (int) Math.ceil(h.max * share - 1e-4f)));
            h.invulnerableLeft = Math.max(h.invulnerableLeft, d.safeSeconds);
        }
        d.down = false;
        d.left = 0f;
        d.helped = 0f;
        d.helper = World.NONE;
        events.publish(new StoodUp(entity, helper));
    }

    @Override
    protected void begin() {
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Downed d = world().get(e, Downed.class);
            world().transforms().getWorldPosition(e, at);
            float most = STILL * step;
            d.still = Math.abs(at.x - d.lastX) <= most && Math.abs(at.z - d.lastZ) <= most;   // never the first time
            d.lastX = at.x;
            d.lastZ = at.z;
        }
    }

    @Override
    protected void process(int entity, float delta) {
        step = delta;
        Downed d = world().get(entity, Downed.class);
        if (!d.down) {
            if (!warned && world().get(entity, Health.class) == null) {
                warned = true;
                LOG.error("Entity " + entity + " (" + world().name(entity) + ") has Downed but no Health: it "
                        + "never goes down");
            }
            return;
        }
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            intent.moveX = 0f;
            intent.moveZ = 0f;
            intent.faceX = 0f;
            intent.faceZ = 0f;
            intent.firing = false;
            intent.dodge = false;
            intent.jump = false;
        }
        if (d.left <= 0f) {
            return;
        }
        d.helper = helper(entity, d);
        float part = d.helpSeconds > 0f ? delta / d.helpSeconds : 1f;
        if (d.helper != World.NONE) {
            d.helped += part;
            if (d.helped >= 1f - 1e-4f) {
                standUp(entity, d, d.health, d.helper);
            }
            return;
        }
        d.helped = Math.max(0f, d.helped - part);
        d.left -= delta;
        if (d.left <= 0f) {
            d.left = 0f;
            d.helped = 0f;
            events.publish(new HelpTooLate(entity));
        }
    }

    /** The nearest friend who stands still beside them. */
    private int helper(int entity, Downed d) {
        world().transforms().getWorldPosition(entity, at);
        int team = team(entity);
        int found = World.NONE;
        float best = d.reach * d.reach;
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (e == entity || team(e) != team || !world().get(e, Downed.class).still || !stands(world(), e)) {
                continue;
            }
            world().transforms().getWorldPosition(e, other);
            float dx = other.x - at.x;
            float dz = other.z - at.z;
            if (dx * dx + dz * dz <= best) {
                best = dx * dx + dz * dz;
                found = e;
            }
        }
        return found;
    }

    private int team(int entity) {
        Team t = world().get(entity, Team.class);
        return t == null ? 0 : t.id;
    }
}
