package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Noise;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.Objects;

/**
 * Explosions that throw the place about (F3-088). Each one, in a fixed step after the physics step:
 * <ol>
 *   <li>finds the bodies and characters within its radius;</li>
 *   <li>checks cover with a ray from the centre to each one's centre (and to a character's head): static ground or a
 *       wall in between cuts push and damage to {@link Explosion#coverShare}; bodies and characters do not cover;</li>
 *   <li>pushes dynamic bodies by an impulse, and characters by knockback that also lifts them off the ground, both by
 *       falloff and cover, turned up by {@link Explosion#upward};</li>
 *   <li>damages what has {@code Health} the same way (so it breaks crates, F3-087);</li>
 *   <li>publishes {@link Exploded} and a {@code Noise} as loud as four radii, and shows its {@link Effects}.</li>
 * </ol>
 * An {@link Explosive} prop goes off {@link Explosive#fuse} seconds after its {@code Health} reaches 0 or it breaks by a
 * strike, with the named values of its {@link Explosive#explosion}. At most {@code maxPerFrame} explosions are resolved
 * in a step; the rest wait for the next.
 *
 * <pre>{@code
 * Explosions explosions = new Explosions(world(), physics, events, health, Effects.of(particles, audio, world()), 4);
 * explosions.defineAll(assets);                 // explosion.* JSON assets: the values barrels name
 * world().addSystem(new PhysicsSystem(world(), physics));
 * world().addSystem(explosions);                 // after it
 * }</pre>
 */
@PublicApi
public final class Explosions extends EntitySystem {

    /** The asset ID prefix {@link #defineAll(Assets)} looks for. */
    public static final String PREFIX = "explosion.";
    /** How loud an explosion is, in radii ({@code Noise.loudness}). */
    public static final float LOUDNESS = 4f;

    /** Seconds a character's knockback lasts at the speed the push gives it; how far it is thrown. */
    public float characterSeconds = 0.4f;

    /** The system's clock: one entity, so that fuses burn while no {@link Explosive} is left. */
    static final class Clock {
    }

    /** An explosion waiting for its fuse or its turn. */
    private static final class Pending {
        final Explosion values = new Explosion();
        float delay;
        /** The prop that goes off, or {@link World#NONE}. */
        int source = World.NONE;
    }

    private final Physics physics;
    private final EventBus events;
    private final HealthSystem health;
    private final Effects effects;
    private final int maxPerFrame;
    private final ObjectMap<String, Explosion> defined = new ObjectMap<>();
    private final Family explosives;
    /** In the order set off. */
    private final Array<Pending> waiting = new Array<>(true, 16);
    private final Array<Pending> free = new Array<>(false, 16);
    private final IntArray found = new IntArray();
    private final IntArray ignore = new IntArray();
    private final CastHit hit = new CastHit();
    private final Vector3 at = new Vector3();
    private final Vector3 top = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 push = new Vector3();
    private final Subscription died;
    private final Subscription broken;
    private int clock = World.NONE;
    private int resolved;
    private int resolvedLast;
    private float lastMillis;

    /**
     * @param maxPerFrame explosions resolved in one step at most (4 on the phone); the rest wait for the next
     * @throws IllegalArgumentException if {@code maxPerFrame} is less than 1
     */
    public Explosions(World world, Physics physics, EventBus events, HealthSystem health, Effects effects,
            int maxPerFrame) {
        super(Phase.FIXED, world.family(Clock.class));
        this.physics = Objects.requireNonNull(physics, "physics");
        this.events = Objects.requireNonNull(events, "events");
        this.health = Objects.requireNonNull(health, "health");
        this.effects = Objects.requireNonNull(effects, "effects");
        if (maxPerFrame < 1) {
            throw new IllegalArgumentException("maxPerFrame must be at least 1, not " + maxPerFrame);
        }
        this.maxPerFrame = maxPerFrame;
        explosives = world.family(Explosive.class);
        died = events.on(Died.class, d -> light(d.entity(), d.killer()));
        broken = events.on(PropBroken.class, b -> light(b.entity(), World.NONE));
        clock = world.create();
        world.add(clock, new Clock());
    }

    // ---- named values ----

    /** Names a set of values for {@link Explosive#explosion}; they are copied. */
    public Explosions define(String id, Explosion values) {
        Objects.requireNonNull(id, "id");
        if (!(values.radius > 0f)) {
            throw new IllegalArgumentException(id + ": radius must be more than 0, not " + values.radius);
        }
        defined.put(id, new Explosion().set(values));
        return this;
    }

    /**
     * Defines every JSON asset whose ID starts with {@value #PREFIX} under its ID, such as {@code explosion.barrel}
     * from {@code explosions/barrel.explosion.json}; returns how many.
     *
     * @throws IllegalArgumentException naming the file, for a wrong value
     */
    public int defineAll(Assets assets) {
        int count = 0;
        for (String id : assets.ids()) {
            if (id.startsWith(PREFIX) && "json".equals(assets.type(id))) {
                String where = assets.path(id) != null ? assets.path(id) : id;
                defined.put(id, Explosion.parse(assets.get(id, JsonValue.class), where));
                count++;
            }
        }
        return count;
    }

    /** The named values, or null. Do not change them. */
    public Explosion defined(String id) {
        return defined.get(id);
    }

    // ---- requests ----

    /**
     * Sets off an explosion in the next fixed step (or later, past {@code maxPerFrame}); the values are copied.
     *
     * @throws IllegalArgumentException if the radius is 0 or less
     */
    public void explode(Explosion explosion) {
        queue(explosion, 0f, World.NONE);
    }

    /** Explosions set off and not yet resolved, fuses included. */
    public int waiting() {
        return waiting.size;
    }

    /** Explosions resolved in the last step. */
    public int resolvedLastStep() {
        return resolvedLast;
    }

    /** Milliseconds the explosions of the last step that resolved any took, effects included. */
    public float lastMillis() {
        return lastMillis;
    }

    /** Stops listening to the events (a scene's end does it when the system was made in the scene). */
    public void dispose() {
        died.cancel();
        broken.cancel();
    }

    // ---- the step ----

    @Override
    protected void begin() {
        for (int i = 0; i < explosives.size(); i++) {
            int e = explosives.entities().get(i);
            Explosive x = world().get(e, Explosive.class);
            if (!x.checked) {
                values(e, x);
                x.checked = true;
            }
        }
        if (!world().isAlive(clock)) {   // the world was cleared
            clock = world().create();
            world().add(clock, new Clock());
        }
    }

    @Override
    protected void process(int entity, float delta) {
        long start = System.nanoTime();
        resolved = 0;
        int n = waiting.size;   // explosions set off by these ones wait at least a step
        for (int i = 0; i < n; i++) {
            waiting.get(i).delay -= delta;
        }
        for (int i = 0; i < n && resolved < maxPerFrame; i++) {
            Pending p = waiting.get(i);
            if (p.delay <= 0f) {
                resolve(p);
                resolved++;
            }
        }
        for (int i = waiting.size - 1; i >= 0; i--) {
            Pending p = waiting.get(i);
            if (p.values.radius < 0f) {   // resolved
                waiting.removeIndex(i);
                free.add(p);
            }
        }
        resolvedLast = resolved;
        if (resolved > 0) {
            lastMillis = (System.nanoTime() - start) / 1e6f;
        }
    }

    @Override
    protected void removed() {
        free.addAll(waiting);
        waiting.clear();
        clock = World.NONE;
    }

    // ---- fuses ----

    private void light(int entity, int killer) {
        Explosive x = world().isAlive(entity) ? world().get(entity, Explosive.class) : null;
        if (x == null || x.lit) {
            return;
        }
        x.lit = true;
        Explosion values = values(entity, x);
        world().transforms().getWorldPosition(entity, at);
        Pending p = queue(values, Math.max(0f, x.fuse), entity);
        p.values.centre.set(at);
        p.values.owner = killer;
    }

    private Explosion values(int entity, Explosive x) {
        Explosion values = x.explosion == null ? null : defined.get(x.explosion);
        if (values == null) {
            String name = world().name(entity);
            throw new IllegalStateException((name != null ? name : "entity " + entity) + ": explosion '" + x.explosion
                    + "' is not defined (Explosions.define or defineAll)");
        }
        return values;
    }

    private Pending queue(Explosion values, float delay, int source) {
        if (!(values.radius > 0f)) {
            throw new IllegalArgumentException("radius must be more than 0, not " + values.radius);
        }
        Pending p = free.size > 0 ? free.pop() : new Pending();
        p.values.set(values);
        p.delay = delay;
        p.source = source;
        waiting.add(p);
        return p;
    }

    // ---- resolving ----

    private void resolve(Pending p) {
        Explosion e = p.values;
        int source = p.source;
        if (source != World.NONE && world().isAlive(source)) {
            Explosive x = world().get(source, Explosive.class);
            if (x != null && x.lit) {   // still there: it goes off where it is now, and is gone
                world().transforms().getWorldPosition(source, e.centre);
                world().destroy(source);
            }
        }
        float cx = e.centre.x;
        float cy = e.centre.y;
        float cz = e.centre.z;
        physics.overlapSphere(e.centre, e.radius, e.mask, found);
        int pushed = 0;
        for (int i = 0; i < found.size; i++) {
            int target = found.get(i);
            if (target != source && world().isAlive(target) && reach(e, target, source)) {
                pushed++;
            }
        }
        events.publish(new Exploded(cx, cy, cz, e.radius, e.owner, pushed));
        events.publish(new Noise(cx, cy, cz, e.radius * LOUDNESS, e.owner));
        if (e.effect != null && !e.effect.isEmpty()) {
            effects.burst(e.effect, cx, cy, cz);
        }
        if (e.sound != null && !e.sound.isEmpty()) {
            effects.sound(e.sound, cx, cy, cz);
        }
        if (e.shake > 0f) {
            effects.shake(e.shake, cx, cy, cz, e.radius);
        }
        e.radius = -1f;   // resolved
    }

    /** Pushes and damages one thing in the radius; true if it was pushed. */
    private boolean reach(Explosion e, int target, int source) {
        RigidBody body = world().get(target, RigidBody.class);
        CapsuleBody capsule = body == null ? world().get(target, CapsuleBody.class) : null;
        if (body != null && body.trigger) {
            return false;
        }
        world().transforms().getWorldPosition(target, at);
        if (capsule != null) {
            float height = physics.capsuleHeight(target);
            top.set(at).add(0f, height * 0.9f, 0f);
            at.add(0f, height * 0.5f, 0f);
        }
        float distance = at.dst(e.centre);
        float share = e.falloff(distance);
        if (share <= 0f) {
            return false;
        }
        boolean open = clear(e.centre, at, target, source) || capsule != null && clear(e.centre, top, target, source);
        if (!open) {
            share *= e.coverShare;
        }
        float impulse = e.push * share;
        way.set(at).sub(e.centre);
        if (way.len2() < 1e-8f) {
            way.set(0f, 1f, 0f);
        }
        way.nor();
        float up = Math.max(0f, Math.min(1f, e.upward));
        push.set(way).scl(1f - up).add(0f, up, 0f).nor().scl(impulse);
        int amount = Math.round(e.damage * share);
        Health h = world().get(target, Health.class);
        boolean pushed = false;
        if (body != null) {
            if (body.type == RigidBody.Type.DYNAMIC && impulse > 0f) {
                physics.addImpulse(target, push.x, push.y, push.z);
                pushed = true;
                float mass = Math.max(1e-3f, physics.getMass(target));
                if (h != null && amount > 0) {   // the speed it gets, for the pieces if it breaks (F3-087)
                    health.damage(target, amount, e.owner, push.x / mass, push.y / mass, push.z / mass);
                }
            } else if (h != null && amount > 0) {
                health.damage(target, amount, e.owner, 0f, 0f, 0f);
            }
            return pushed;
        }
        if (capsule == null) {
            if (h != null && amount > 0) {
                health.damage(target, amount, e.owner, 0f, 0f, 0f);
            }
            return false;
        }
        float mass = Math.max(1e-3f, capsule.mass);
        float kx = push.x / mass * characterSeconds;
        float kz = push.z / mass * characterSeconds;
        CharacterController c = world().get(target, CharacterController.class);
        if (c != null && c.takesKnockback && impulse > 0f) {
            float lift = push.y / mass * c.knockbackScale;
            if (lift > c.velocity.y) {
                c.velocity.y = lift;   // above 0: it leaves the ground
            }
            pushed = true;
        }
        if (h != null && amount > 0) {
            health.damage(target, amount, e.owner, kx, 0f, kz);   // the controller takes the knockback from it
        } else if (c != null && c.takesKnockback) {
            c.knockback(kx * c.knockbackScale, kz * c.knockbackScale);
        }
        return pushed;
    }

    /**
     * Whether nothing that gives cover lies between the centre and {@code to}: a ray that passes bodies and
     * characters; static and kinematic bodies cover.
     */
    private boolean clear(Vector3 from, Vector3 to, int target, int source) {
        way.set(to).sub(from);
        float length = way.len();
        if (length < 1e-4f) {
            return true;
        }
        way.scl(1f / length);
        ignore.clear();
        ignore.add(target);
        if (source != World.NONE) {
            ignore.add(source);
        }
        for (int tries = 0; tries < 6; tries++) {
            if (!physics.raycast(from, way, length, ~0, ignore, hit) || hit.entity == target) {
                return true;
            }
            RigidBody b = world().get(hit.entity, RigidBody.class);
            if (b != null && b.type != RigidBody.Type.DYNAMIC && !b.trigger) {
                return false;
            }
            ignore.add(hit.entity);
        }
        return true;
    }
}
