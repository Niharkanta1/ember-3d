package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.particles.Particles;
import dev.ember3d.physics.BodiesHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * Breaks {@link Breakable} props into their pieces and fades the pieces out (F3-087).
 *
 * <pre>{@code
 * HealthSystem health = new HealthSystem(world(), events);
 * world().addSystem(health);
 * world().addSystem(new PropBreakSystem(world(), physics, prefabs, events, health, new PieceSettings())
 *         .particles(context.particles()).audio(context.audio()).drops(loot));
 * }</pre>
 *
 * <ul>
 *   <li>A prop breaks when its {@code Health} dies (shots, explosions: any {@code HealthSystem.damage}), when it
 *       strikes something faster than {@link Breakable#breakSpeed} ({@link BodiesHit}: health lost by
 *       {@link Breakable#impactDamage} per m/s over it, or at once without {@code Health}), or on {@link #breakProp}.
 *       </li>
 *   <li>The break happens at the next flush of the events: the prop is destroyed, its pieces are made at its pose
 *       with its velocity, its last push and a little spin, its effect and sound play, its drops are rolled, and
 *       {@link PropBroken} is published. {@code WorldState} keeps a destroyed prop of a generated area broken.</li>
 *   <li>Pieces are kept per prefab for reuse (a used one only loses its body and model), put on
 *       {@link PieceSettings#layer}, and dissolve over the end of their life
 *       (their material should use {@code ember.dissolve}); at most {@link PieceSettings#maxPieces}, oldest first.</li>
 * </ul>
 *
 * A piece prefab without a dynamic {@code RigidBody} is an error when a prop that names it is first seen. A prop's
 * {@code Health.destroyOnDeath} must stay false: the prop is needed until its pieces are made.
 */
@PublicApi
public final class PropBreakSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.physics");
    /** The most pieces a prop may have. */
    public static final int MAX_PIECES_PER_PROP = 6;
    /** The dissolve parameter of {@code ember.dissolve} (F3-016). */
    static final String AMOUNT = "amount";

    /**
     * A piece of a broken prop: its age, its prefab, and the body and model it gets back when it is used again. A
     * piece that is not in use keeps its entity, {@code Transform} and {@code MaterialParams}, without body or model.
     */
    static final class Debris {
        float age;
        float life;
        boolean active;
        String prefab;
        RigidBody body;
        Model model;
    }

    /** A break waiting for the next flush. */
    private record Request(int entity) {
    }

    /** Pieces of a prefab to make ahead, at the next flush: pools cannot be filled while a system runs. */
    private record Warm(String prefab) {
    }

    private final Physics physics;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final HealthSystem health;
    private final PieceSettings settings;
    private final Family props;
    /** Pieces not in use, by prefab. */
    private final ObjectMap<String, IntArray> parked = new ObjectMap<>();
    private final ObjectSet<String> checkedPieces = new ObjectSet<>();
    private final ObjectSet<String> warned = new ObjectSet<>();
    /** Live pieces, oldest first. */
    private final IntArray live = new IntArray();
    private final Subscription died;
    private final Subscription damaged;
    private final Subscription hit;
    private final Subscription requests;
    private final Subscription warms;
    private final RandomXS128 random = new RandomXS128(0x5EEDL);
    private final Vector3 velocity = new Vector3();
    private final Vector3 offset = new Vector3();
    private final Vector3 out = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private Particles particles;
    private Audio audio;
    private LootRoller drops = LootRoller.NONE;
    private int broken;
    private long frameBreakNanos;
    private int frameBreaks;
    private float lastBreakMillis;
    private int lastBreaks;

    /**
     * @param health damages props that strike things too fast; the system listens to its {@code Died}
     * @param settings read each frame, so they may be changed while playing
     */
    public PropBreakSystem(World world, Physics physics, PrefabLibrary prefabs, EventBus events, HealthSystem health,
            PieceSettings settings) {
        super(Phase.UPDATE, world.family(Debris.class));
        this.physics = Objects.requireNonNull(physics, "physics");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        this.health = Objects.requireNonNull(health, "health");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.props = world.family(Breakable.class);
        died = events.on(Died.class, this::onDied);
        damaged = events.on(Damaged.class, this::onDamaged);
        hit = events.on(BodiesHit.class, this::onHit);
        requests = events.on(Request.class, r -> breakNow(r.entity()));
        warms = events.on(Warm.class, w -> warm(w.prefab()));
    }

    /** Plays {@link Breakable#breakEffect} with these particles ({@code context.particles()}); null for none. */
    public PropBreakSystem particles(Particles particles) {
        this.particles = particles;
        return this;
    }

    /** Plays {@link Breakable#breakSound} with this audio ({@code context.audio()}); null for none. */
    public PropBreakSystem audio(Audio audio) {
        this.audio = audio;
        return this;
    }

    /** Rolls {@link Breakable#drops} with this; {@link LootRoller#NONE} by default. */
    public PropBreakSystem drops(LootRoller drops) {
        this.drops = Objects.requireNonNull(drops, "drops");
        return this;
    }

    /** Breaks the prop at the next flush of the events, whatever its health; nothing for other entities. */
    public void breakProp(int entity) {
        Breakable b = world().isAlive(entity) ? world().get(entity, Breakable.class) : null;
        if (b != null && !b.breaking) {
            b.breaking = true;
            events.queue(new Request(entity));
        }
    }

    /** Pieces alive now. */
    public int pieceCount() {
        return live.size;
    }

    /** Props broken since the system was made. */
    public int brokenCount() {
        return broken;
    }

    /** How long the breaks of the last frame that had any took, pieces, effects and drops included, in ms. */
    public float lastBreakMillis() {
        return lastBreakMillis;
    }

    /** How many props broke in the last frame that had any. */
    public int lastBreakCount() {
        return lastBreaks;
    }

    // ---- each frame ----

    @Override
    protected void begin() {
        if (frameBreaks > 0) {
            lastBreakMillis = frameBreakNanos / 1e6f;
            lastBreaks = frameBreaks;
            frameBreakNanos = 0L;
            frameBreaks = 0;
        }
        IntArray entities = props.entities();
        for (int i = 0; i < entities.size; i++) {
            Breakable b = world().get(entities.get(i), Breakable.class);
            if (!b.checked) {
                check(entities.get(i), b);
            }
        }
    }

    @Override
    protected void process(int piece, float delta) {
        Debris d = world().get(piece, Debris.class);
        if (!d.active) {
            return;
        }
        d.age += delta;
        float fade = Math.min(settings.fade, d.life);
        float left = d.life - d.age;
        if (left <= 0f) {
            retire(piece);
        } else if (left < fade) {
            MaterialParams params = world().get(piece, MaterialParams.class);
            if (params != null) {
                params.set(AMOUNT, 1f - left / fade);
            }
        }
    }

    @Override
    protected void removed() {
        live.clear();
        parked.clear();
    }

    /** Stops listening to the events (a scene's end does it when the system was made in the scene). */
    public void dispose() {
        died.cancel();
        damaged.cancel();
        hit.cancel();
        requests.cancel();
        warms.cancel();
    }

    // ---- events ----

    private void onDied(Died event) {
        breakProp(event.entity());
    }

    private void onDamaged(Damaged event) {
        Breakable b = world().isAlive(event.target()) ? world().get(event.target(), Breakable.class) : null;
        if (b != null) {
            b.lastPush.set(event.knockbackX(), event.knockbackY(), event.knockbackZ());
        }
    }

    private void onHit(BodiesHit event) {
        impact(event.a(), event, 1f);
        impact(event.b(), event, -1f);
    }

    /** {@code side} is 1 for the body the normal points to, -1 for the other. */
    private void impact(int entity, BodiesHit event, float side) {
        Breakable b = world().isAlive(entity) ? world().get(entity, Breakable.class) : null;
        if (b == null || b.breaking || !(b.breakSpeed > 0f) || event.speed() <= b.breakSpeed) {
            return;
        }
        float over = event.speed() - b.breakSpeed;
        b.lastPush.set(event.normalX(), event.normalY(), event.normalZ()).scl(side * over * 0.5f);
        Health h = world().get(entity, Health.class);
        if (h == null) {
            breakProp(entity);
            return;
        }
        int other = side > 0f ? event.b() : event.a();
        health.damage(entity, Math.max(1, (int) Math.ceil(over * b.impactDamage)), other, 0f, 0f, 0f);
    }

    // ---- breaking ----

    /** Runs at a flush, outside the systems, so the pieces' components are there at once. */
    private void breakNow(int prop) {
        if (!world().isAlive(prop)) {
            return;
        }
        Breakable b = world().get(prop, Breakable.class);
        Transform t = world().get(prop, Transform.class);
        if (b == null || t == null) {
            return;
        }
        long start = System.nanoTime();
        if (!b.checked) {
            check(prop, b);
        }
        RigidBody body = world().get(prop, RigidBody.class);
        if (body != null && body.type == RigidBody.Type.DYNAMIC) {
            physics.getVelocity(prop, velocity);
        } else {
            velocity.setZero();
        }
        rotation.set(t.rotation);
        float x = t.position.x;
        float y = t.position.y;
        float z = t.position.z;
        int made = 0;
        for (int i = 0; i < b.pieces.length; i++) {
            if (makePiece(b, i, t)) {
                made++;
            }
        }
        if (particles != null && b.breakEffect != null && !b.breakEffect.isEmpty()) {
            particles.burst(b.breakEffect, x, y, z, 0f, 1f, 0f);
        }
        if (audio != null && b.breakSound != null && !b.breakSound.isEmpty()) {
            audio.playAt(b.breakSound, x, y, z);
        }
        if (b.drops != null && !b.drops.isEmpty()) {
            String drop = drops.roll(b.drops, seed(prop, x, z));
            if (drop != null) {
                prefabs.spawn(world(), drop, x, y + 0.3f, z);
            }
        }
        broken++;
        events.publish(new PropBroken(prop, world().name(prop), x, y, z, made));
        world().destroy(prop);
        frameBreakNanos += System.nanoTime() - start;
        frameBreaks++;
    }

    private boolean makePiece(Breakable b, int i, Transform t) {
        String prefab = b.pieces[i];
        if (prefab == null || prefab.isEmpty()) {
            return false;
        }
        while (live.size >= Math.max(1, settings.maxPieces)) {
            retire(live.first());
        }
        offset.set(component(b.pieceOffsets, i * 3), component(b.pieceOffsets, i * 3 + 1),
                component(b.pieceOffsets, i * 3 + 2)).scl(t.scale);
        rotation.transform(offset);
        out.set(t.position).add(offset);
        int piece = obtain(prefab, out.x, out.y, out.z);
        Transform pt = world().get(piece, Transform.class);
        if (pt != null) {
            pt.rotation.set(rotation);
            pt.teleport(out.x, out.y, out.z);
        }
        RigidBody body = world().get(piece, RigidBody.class);
        body.layer = settings.layer;
        body.mask = settings.mask;
        float push = i < b.piecePushes.length ? b.piecePushes[i] : 1f;
        float len = offset.len();
        float s = len > 1e-4f ? settings.scatter / len : 0f;
        physics.setVelocity(piece, velocity.x + b.lastPush.x * push + offset.x * s,
                velocity.y + b.lastPush.y * push + offset.y * s, velocity.z + b.lastPush.z * push + offset.z * s);
        float spin = settings.spin;
        physics.setSpin(piece, (random.nextFloat() * 2f - 1f) * spin, (random.nextFloat() * 2f - 1f) * spin,
                (random.nextFloat() * 2f - 1f) * spin);
        Debris d = world().get(piece, Debris.class);
        d.age = 0f;
        d.life = Math.max(0.01f, settings.pieceLife);
        d.active = true;
        world().get(piece, MaterialParams.class).set(AMOUNT, 0f);
        live.add(piece);
        return true;
    }

    /** A piece of the prefab at (x, y, z): one not in use with its body and model back, or a new one. At a flush. */
    private int obtain(String prefab, float x, float y, float z) {
        IntArray free = parked.get(prefab);
        while (free != null && free.size > 0) {
            int piece = free.pop();
            if (!world().isAlive(piece)) {
                continue;
            }
            Debris d = world().get(piece, Debris.class);
            world().get(piece, Transform.class).teleport(x, y, z);
            world().add(piece, d.body);
            if (d.model != null) {
                world().add(piece, d.model);
            }
            return piece;
        }
        return spawn(prefab, x, y, z);
    }

    /** A new piece of the prefab. At a flush. */
    private int spawn(String prefab, float x, float y, float z) {
        int piece = prefabs.spawn(world(), prefab, x, y, z);
        Debris d = world().add(piece, new Debris());
        d.prefab = prefab;
        d.body = world().get(piece, RigidBody.class);
        d.model = world().get(piece, Model.class);
        if (!world().has(piece, MaterialParams.class)) {
            world().add(piece, new MaterialParams());
        }
        return piece;
    }

    /** Makes {@link PieceSettings#warm} pieces of the prefab and puts them aside. At a flush. */
    private void warm(String prefab) {
        IntArray free = parked.get(prefab);
        for (int i = free == null ? 0 : free.size; i < settings.warm; i++) {
            park(spawn(prefab, 0f, -1000f, 0f));
        }
    }

    /** Takes the piece's body and model off and keeps it for the next piece of its prefab. */
    private void park(int piece) {
        Debris d = world().get(piece, Debris.class);
        d.active = false;
        world().remove(piece, RigidBody.class);
        if (d.model != null) {
            world().remove(piece, Model.class);
        }
        IntArray free = parked.get(d.prefab);
        if (free == null) {
            free = new IntArray();
            parked.put(d.prefab, free);
        }
        free.add(piece);
    }

    private void retire(int piece) {
        live.removeValue(piece);
        if (!world().isAlive(piece)) {
            return;
        }
        Debris d = world().get(piece, Debris.class);
        if (d != null && d.active) {
            park(piece);
        }
    }

    // ---- checks ----

    private void check(int prop, Breakable b) {
        b.checked = true;
        String name = world().name(prop) != null ? world().name(prop) : "entity " + prop;
        if (b.pieces.length > MAX_PIECES_PER_PROP) {
            throw new IllegalStateException(name + ": Breakable has " + b.pieces.length + " pieces; at most "
                    + MAX_PIECES_PER_PROP);
        }
        for (String piece : b.pieces) {
            if (piece != null && !checkedPieces.contains(piece)) {
                checkPiece(name, piece);
                checkedPieces.add(piece);
                if (settings.warm > 0) {
                    events.queue(new Warm(piece));
                }
            }
        }
        if (!(b.breakSpeed > 0f) && !world().has(prop, Health.class)) {
            warnOnce(name + ": Breakable without Health and with breakSpeed 0 can never break (but by breakProp)");
        }
        Health h = world().get(prop, Health.class);
        if (h != null && h.destroyOnDeath) {
            warnOnce(name + ": Health.destroyOnDeath is set on a Breakable; it is gone before its pieces are made");
        }
        RigidBody body = world().get(prop, RigidBody.class);
        if (b.breakSpeed > 0f && body != null && !(body.hitSpeed > 0f && body.hitSpeed <= b.breakSpeed)) {
            warnOnce(name + ": Breakable.breakSpeed is " + b.breakSpeed + " but RigidBody.hitSpeed is "
                    + body.hitSpeed + "; set hitSpeed to at most breakSpeed, or it never breaks by striking");
        }
    }

    private void checkPiece(String prop, String piece) {
        if (!prefabs.contains(piece)) {
            throw new IllegalStateException(prop + ": piece '" + piece + "' is not a prefab of the manifest");
        }
        JsonValue components = prefabs.data(piece).get("components");
        JsonValue body = components == null ? null : components.get("RigidBody");
        if (body == null || !"DYNAMIC".equals(body.getString("type", "STATIC"))) {
            throw new IllegalStateException(prop + ": piece '" + piece + "' needs a dynamic RigidBody");
        }
    }

    private void warnOnce(String message) {
        if (warned.add(message)) {
            LOG.warn(message);
        }
    }

    private static float component(float[] values, int i) {
        return i < values.length ? values[i] : 0f;
    }

    private static long seed(int entity, float x, float z) {
        long h = entity * 0x9E3779B97F4A7C15L;
        h ^= Float.floatToIntBits(x) * 0xC2B2AE3D27D4EB4FL;
        return h ^ Float.floatToIntBits(z);
    }
}
