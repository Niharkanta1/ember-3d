package dev.ember3d.physics;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.internal.BodyData;
import dev.ember3d.physics.internal.PhysicsScene;
import dev.ember3d.physics.internal.ShapeData;
import java.util.Objects;

/**
 * The bodies of one world (F3-060): makes one for every entity with a {@link RigidBody} and a {@code Transform}, moves
 * them, and lets games push them.
 *
 * <pre>{@code
 * Physics physics = new Physics(world(), context.assets());
 * world().addSystem(new PhysicsSystem(world(), physics));   // steps it, and frees it when the scene ends
 * }</pre>
 *
 * <ul>
 *   <li>A <b>dynamic</b> body writes its entity's {@code Transform} while it is awake. If the game changes the
 *       transform, the body moves there, wakes and keeps its velocity; use {@code teleport} so the jump is not
 *       blended.</li>
 *   <li>A <b>kinematic</b> body goes where its {@code Transform} says within the next step and pushes what is in its
 *       way. After {@code teleport} it is placed there without pushing.</li>
 *   <li>A <b>static</b> body is read once: call {@link #refresh} after moving it.</li>
 * </ul>
 *
 * <p>Components added or removed and entities destroyed are noticed at the next step; the calls for an entity notice an
 * added component at once. Calls that push do nothing for static and kinematic bodies. Metres, kilograms, seconds,
 * newtons; spin in degrees per second. No call allocates, except where a body is made. Use from the game thread.
 */
@PublicApi
public final class Physics implements Disposable {

    private static final Log LOG = Log.get("physics");
    /** A step is split into parts of about this length. */
    private static final float PART = 1f / 60f;
    /** How far a child entity's world pose may be off before it counts as moved by the game (rounding). */
    private static final float MOVED = 1e-3f;
    private static final float TURNED = 1e-6f;
    /** From this many new bodies in one step the search for pairs is set up anew. */
    private static final int MANY = 64;

    /** One entity's body. */
    private static final class Entry {
        final int entity;
        RigidBody component;
        Transform transform;
        /** Null when the component was rejected for {@link #rejected}. */
        PhysicsScene.Body body;
        String rejected;
        RigidBody.Type type;
        /** Awake after the last step, so its pose must be read. */
        boolean awake;
        int awakeStamp;
        int stamp;
        /** The transform the body has, as last written or read: {@link Physics#remember}. */
        final Vector3 position = new Vector3();
        final Quaternion rotation = new Quaternion();
        int jumps;
        /** A kinematic body that moved in the last step. */
        boolean moving;
        boolean warnedNumbers;

        Entry(int entity) {
            this.entity = entity;
        }
    }

    private final World world;
    private final Family family;
    private final ShapeReader shapes;
    private final int maxBodies;
    private final int maxMovingBodies;
    private final float fallLimit;
    /** Null once disposed. */
    private PhysicsScene scene;
    private final IntMap<Entry> byEntity = new IntMap<>();
    private final Array<Entry> entries = new Array<>(false, 64);
    /** The entry of each body by the physics library's number, to go through the awake ones only. */
    private final Entry[] byIndex;
    private final BodyData data = new BodyData();
    private final Vector3 position = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Vector3 scale = new Vector3();
    private int bodies;
    private int moving;
    private int stamp;
    private boolean hasSystem;
    private boolean stepped;
    private boolean warnedNoSystem;
    private final long madeInFrame = frame();

    /** Physics with the default settings, for bodies without model shapes. */
    public Physics(World world) {
        this(world, null, new PhysicsConfig());
    }

    /** Physics with the default settings; {@code assets} gives the models of {@code HULL} and {@code MESH} bodies. */
    public Physics(World world, Assets assets) {
        this(world, Objects.requireNonNull(assets, "assets"), new PhysicsConfig());
    }

    public Physics(World world, PhysicsConfig config) {
        this(world, null, config);
    }

    /**
     * @param assets gives the models of {@code HULL} and {@code MESH} bodies; may be null
     * @throws IllegalStateException if the physics library does not load, for example below Android 10
     */
    public Physics(World world, Assets assets, PhysicsConfig config) {
        this.world = Objects.requireNonNull(world, "world");
        Objects.requireNonNull(config, "config");
        if (config.maxMovingBodies < 1 || config.maxMovingBodies > 65536) {
            throw new IllegalArgumentException("PhysicsConfig.maxMovingBodies must be 1 to 65536, not "
                    + config.maxMovingBodies);
        }
        if (config.maxBodies < config.maxMovingBodies || config.maxBodies > 1 << 20) {
            throw new IllegalArgumentException("PhysicsConfig.maxBodies must be from maxMovingBodies ("
                    + config.maxMovingBodies + ") to " + (1 << 20) + ", not " + config.maxBodies);
        }
        numbers("PhysicsConfig.gravity", config.gravity.x, config.gravity.y, config.gravity.z);
        maxBodies = config.maxBodies;
        maxMovingBodies = config.maxMovingBodies;
        fallLimit = config.fallLimit;
        byIndex = new Entry[maxBodies];
        shapes = new ShapeReader(assets);
        family = world.family(RigidBody.class, Transform.class);
        scene = new PhysicsScene(maxBodies, maxMovingBodies);
        scene.setGravity(config.gravity.x, config.gravity.y, config.gravity.z);
    }

    // ---- moving bodies ------------------------------------------------------------------------------------------

    /** Metres per second squared. Wakes every body. */
    public void setGravity(float x, float y, float z) {
        numbers("setGravity", x, y, z);
        scene().setGravity(x, y, z);
        for (int i = 0; i < entries.size; i++) {
            Entry entry = entries.get(i);
            if (entry.type == RigidBody.Type.DYNAMIC && entry.body != null) {
                scene.wake(entry.body);
            }
        }
    }

    /** The velocity in metres per second, written into {@code out}. */
    public Vector3 getVelocity(int body, Vector3 out) {
        Entry entry = entry(body, "getVelocity");
        if (entry.type == RigidBody.Type.STATIC) {
            return out.setZero();
        }
        scene.readVelocity(entry.body);
        return out.set(scene.x, scene.y, scene.z);
    }

    /** Sets a dynamic body's velocity in metres per second. */
    public void setVelocity(int body, float x, float y, float z) {
        Entry entry = pushed(body, "setVelocity", x, y, z);
        if (entry != null) {
            scene.setVelocity(entry.body, x, y, z);
        }
    }

    /** The spin around the world's X, Y and Z in degrees per second, written into {@code out}. */
    public Vector3 getSpin(int body, Vector3 out) {
        Entry entry = entry(body, "getSpin");
        if (entry.type == RigidBody.Type.STATIC) {
            return out.setZero();
        }
        scene.readSpin(entry.body);
        return out.set(scene.x, scene.y, scene.z).scl(MathUtils.radiansToDegrees);
    }

    /** Sets a dynamic body's spin around the world's X, Y and Z in degrees per second. */
    public void setSpin(int body, float x, float y, float z) {
        Entry entry = pushed(body, "setSpin", x, y, z);
        if (entry != null) {
            float r = MathUtils.degreesToRadians;
            scene.setSpin(entry.body, x * r, y * r, z * r);
        }
    }

    /** Pushes a dynamic body at its centre of mass with newtons, for the next step only: call it every fixed step. */
    public void addForce(int body, float x, float y, float z) {
        Entry entry = pushed(body, "addForce", x, y, z);
        if (entry != null) {
            scene.addForce(entry.body, x, y, z);
        }
    }

    /** Hits a dynamic body at its centre of mass: its velocity changes at once by newton seconds over its mass. */
    public void addImpulse(int body, float x, float y, float z) {
        Entry entry = pushed(body, "addImpulse", x, y, z);
        if (entry != null) {
            scene.addImpulse(entry.body, x, y, z);
        }
    }

    /** Hits a dynamic body at a point in the world, which also turns it. */
    public void addImpulseAt(int body, float x, float y, float z, float atX, float atY, float atZ) {
        Entry entry = pushed(body, "addImpulseAt", x, y, z);
        numbers("addImpulseAt", atX, atY, atZ);
        if (entry != null) {
            scene.addImpulse(entry.body, x, y, z, atX, atY, atZ);
        }
    }

    // ---- asking -------------------------------------------------------------------------------------------------

    /** Kilograms; 0 for static and kinematic bodies. */
    public float getMass(int body) {
        return entry(body, "getMass").body.mass;
    }

    /** Whether the entity has a body, or gets one for its {@code RigidBody} now. */
    public boolean hasBody(int entity) {
        scene();
        Entry entry = find(entity);
        return entry != null && entry.body != null;
    }

    /** Whether the body is being moved; bodies at rest fall asleep after a moment. Static bodies are never awake. */
    public boolean isAwake(int body) {
        return scene.awake(entry(body, "isAwake").body);
    }

    /** Wakes a sleeping body; a touch by a moving body does that too. */
    public void wake(int body) {
        scene.wake(entry(body, "wake").body);
    }

    /**
     * Makes the body anew from its {@code RigidBody} and {@code Transform}: call it after changing the component, or
     * after moving or scaling a static body. A dynamic body keeps its velocity and spin. Does nothing for an entity
     * without both components.
     */
    public void refresh(int entity) {
        scene();
        RigidBody component = world.isAlive(entity) ? world.get(entity, RigidBody.class) : null;
        Transform transform = component == null ? null : world.get(entity, Transform.class);
        if (transform == null) {
            return;   // a body that is left over goes at the next step
        }
        Entry entry = byEntity.get(entity);
        if (entry == null || entry.body == null || entry.type != RigidBody.Type.DYNAMIC) {
            if (entry != null) {
                detach(entry);
            }
            attach(entity, component, transform);
            return;
        }
        scene.readVelocity(entry.body);
        float vx = scene.x;
        float vy = scene.y;
        float vz = scene.z;
        scene.readSpin(entry.body);
        float wx = scene.x;
        float wy = scene.y;
        float wz = scene.z;
        detach(entry);
        Entry made = attach(entity, component, transform);
        if (made.body != null && made.type == RigidBody.Type.DYNAMIC) {
            scene.setVelocity(made.body, vx, vy, vz);
            scene.setSpin(made.body, wx, wy, wz);
        }
    }

    /** Bodies of all types. */
    public int bodyCount() {
        return bodies;
    }

    /** Dynamic and kinematic bodies that are awake. */
    public int awakeCount() {
        return scene().awakeCount();
    }

    // ---- stepping -----------------------------------------------------------------------------------------------

    /**
     * Moves everything by {@code delta} seconds; {@link PhysicsSystem} calls it. With 0 only added and removed
     * components are noticed.
     */
    public void step(float delta) {
        scene();
        stepped = true;
        boolean many = sync();
        if (!(delta > 0f)) {
            return;
        }
        if (many) {
            scene.optimize();
        }
        for (int i = 0; i < entries.size; i++) {
            Entry entry = entries.get(i);
            if (entry.body == null) {
                continue;
            }
            if (entry.type == RigidBody.Type.DYNAMIC) {
                followGame(entry);
            } else if (entry.type == RigidBody.Type.KINEMATIC) {
                move(entry, delta);
            }
        }
        if (scene.awakeCount() == 0) {
            return;   // everything sleeps, so a step would change nothing
        }
        scene.step(delta, Math.max(1, Math.round(delta / PART)));
        int awake = scene.listAwake();
        for (int i = 0; i < awake; i++) {
            Entry entry = byIndex[scene.listed(i)];
            entry.awake = true;
            entry.awakeStamp = stamp;
        }
        for (int i = 0; i < entries.size; i++) {
            Entry entry = entries.get(i);
            if (!entry.awake || entry.type != RigidBody.Type.DYNAMIC) {
                continue;
            }
            write(entry);   // also in the step in which it fell asleep, as that still moved it
            entry.awake = entry.awakeStamp == stamp;
            if (entry.awake && scene.y < fallLimit) {
                LOG.debug(name(entry.entity) + " fell below PhysicsConfig.fallLimit and was stopped");
                scene.stop(entry.body);
                entry.awake = false;
            }
        }
    }

    /** Frees every body; {@link PhysicsSystem} calls it when the scene ends. A second call does nothing. */
    @Override
    public void dispose() {
        if (scene == null) {
            return;
        }
        for (Entry entry : entries) {
            if (entry.body != null) {
                scene.forget(entry.body);
                entry.body = null;
            }
        }
        entries.clear();
        byEntity.clear();
        bodies = 0;
        moving = 0;
        scene.close();
        scene = null;
    }

    void attachSystem(World systemWorld) {
        if (systemWorld != world) {
            throw new IllegalArgumentException("This Physics belongs to another World");
        }
        hasSystem = true;
    }

    /** Makes and frees bodies to match the components; true if many are new. */
    private boolean sync() {
        stamp++;
        IntArray members = family.entities();
        int added = 0;
        for (int i = 0; i < members.size; i++) {
            int entity = members.get(i);
            RigidBody component = world.get(entity, RigidBody.class);
            Entry entry = byEntity.get(entity);
            if (entry != null && entry.component != component) {
                detach(entry);
                entry = null;
            }
            if (entry == null) {
                entry = attach(entity, component, world.get(entity, Transform.class));
                added++;
            }
            entry.stamp = stamp;
        }
        if (entries.size > members.size) {
            for (int i = entries.size - 1; i >= 0; i--) {
                if (entries.get(i).stamp != stamp) {
                    detach(entries.get(i));
                }
            }
        }
        return added >= MANY;
    }

    /** Places a dynamic body where the game put its entity, if it did. */
    private void followGame(Entry entry) {
        Transform t = world.get(entry.entity, Transform.class);
        entry.transform = t;
        boolean child = t.getParent() != World.NONE;
        if (!child && same(t.position, entry.position) && same(t.rotation, entry.rotation)) {
            return;
        }
        if (!readPose(entry)) {
            return;
        }
        if (child && position.epsilonEquals(entry.position, MOVED)
                && 1f - Math.abs(rotation.dot(entry.rotation)) < TURNED) {
            return;
        }
        if (!scene.awake(entry.body)) {
            scene.wakeAround(entry.body);
        }
        scene.place(entry.body, position.x, position.y, position.z, rotation.x, rotation.y, rotation.z, rotation.w);
        remember(entry);
        entry.awake = true;
    }

    /** Sends a kinematic body to its entity's place. */
    private void move(Entry entry, float delta) {
        entry.transform = world.get(entry.entity, Transform.class);
        if (!readPose(entry)) {
            return;
        }
        int jumps = jumps(entry);
        boolean jumped = jumps != entry.jumps;
        boolean same = same(position, entry.position) && same(rotation, entry.rotation);
        entry.jumps = jumps;
        if (jumped && !same) {
            scene.wakeAround(entry.body);
            scene.still(entry.body);
            scene.place(entry.body, position.x, position.y, position.z, rotation.x, rotation.y, rotation.z, rotation.w);
            entry.moving = false;
        } else if (!same) {
            scene.moveTo(entry.body, position.x, position.y, position.z, rotation.x, rotation.y, rotation.z, rotation.w,
                    delta);
            entry.moving = true;
        } else if (entry.moving) {
            scene.still(entry.body);
            entry.moving = false;
        }
        remember(entry);
    }

    /** The jumps of the entity and its parents: one of them jumping takes the body along. */
    private int jumps(Entry entry) {
        int sum = entry.transform.jumps();
        for (int p = entry.transform.getParent(); p != World.NONE;) {
            Transform t = world.get(p, Transform.class);
            sum += t.jumps();
            p = t.getParent();
        }
        return sum;
    }

    /** Copies a dynamic body's pose to its entity. */
    private void write(Entry entry) {
        scene.readPose(entry.body);
        Transform t = entry.transform;
        entry.position.set(scene.x, scene.y, scene.z);
        entry.rotation.set(scene.qx, scene.qy, scene.qz, scene.qw);
        if (t.getParent() == World.NONE) {
            t.position.set(entry.position);
            t.rotation.set(entry.rotation);
        } else {
            world.transforms().setWorldPosition(entry.entity, scene.x, scene.y, scene.z);
            world.transforms().setWorldRotation(entry.entity, entry.rotation);
        }
    }

    // ---- making and freeing bodies ------------------------------------------------------------------------------

    private Entry attach(int entity, RigidBody component, Transform transform) {
        Entry entry = new Entry(entity);
        entry.component = component;
        entry.transform = transform;
        entry.type = component.type;
        entry.stamp = stamp;
        byEntity.put(entity, entry);
        entries.add(entry);
        entry.rejected = make(entry);
        if (entry.rejected != null) {
            LOG.error(name(entity) + " gets no physics body: " + entry.rejected);
            return entry;
        }
        bodies++;
        byIndex[entry.body.index] = entry;
        if (entry.type != RigidBody.Type.STATIC) {
            moving++;
            entry.awake = true;
            entry.jumps = jumps(entry);
        }
        return entry;
    }

    /** Makes the body; returns why it cannot be made, or null. */
    private String make(Entry entry) {
        RigidBody c = entry.component;
        if (c.type == null) {
            return "RigidBody.type is null";
        }
        if (c.layer < 0 || c.layer > 31) {
            return "RigidBody.layer is " + c.layer + " and must be 0 to 31";
        }
        if (!(c.mass > 0f || c.density > 0f) || !Float.isFinite(c.density) || !Float.isFinite(c.mass)) {
            return "RigidBody.density is " + c.density + " and mass " + c.mass + "; one of them must be above 0";
        }
        if (bodies >= maxBodies) {
            return "there are already " + maxBodies + " bodies; raise PhysicsConfig.maxBodies";
        }
        if (c.type != RigidBody.Type.STATIC && moving >= maxMovingBodies) {
            return "there are already " + maxMovingBodies + " moving bodies; raise PhysicsConfig.maxMovingBodies";
        }
        if (!finite(c.startVelocity) || !finite(c.startSpin)) {
            return "RigidBody.startVelocity or startSpin has a number that is not finite";
        }
        if (!readPose(entry)) {
            return "its Transform has a number that is not finite";
        }
        readScale(entry.transform);
        ShapeData shape = shapes.read(c, scale);
        if (shape == null) {
            return shapes.error;
        }
        data.motion = c.type.ordinal();   // static, kinematic, dynamic
        data.x = position.x;
        data.y = position.y;
        data.z = position.z;
        data.qx = rotation.x;
        data.qy = rotation.y;
        data.qz = rotation.z;
        data.qw = rotation.w;
        data.vx = c.startVelocity.x;
        data.vy = c.startVelocity.y;
        data.vz = c.startVelocity.z;
        data.wx = c.startSpin.x * MathUtils.degreesToRadians;
        data.wy = c.startSpin.y * MathUtils.degreesToRadians;
        data.wz = c.startSpin.z * MathUtils.degreesToRadians;
        data.density = c.density;
        data.mass = c.mass;
        data.friction = atLeast0(c.friction);
        data.bounce = Math.min(1f, atLeast0(c.bounce));
        data.linearDamping = atLeast0(c.linearDamping);
        data.angularDamping = atLeast0(c.angularDamping);
        data.gravityScale = Float.isFinite(c.gravityScale) ? c.gravityScale : 1f;
        data.lockRotation = c.lockRotation;
        data.fast = c.fast;
        data.layer = c.layer;
        data.mask = c.mask;
        entry.body = scene.add(shape, data);
        if (entry.body == null) {
            return scene.error;
        }
        remember(entry);
        return null;
    }

    private static float atLeast0(float value) {
        return value > 0f && Float.isFinite(value) ? value : 0f;
    }

    private void detach(Entry entry) {
        if (entry.body != null) {
            byIndex[entry.body.index] = null;
            scene.remove(entry.body);
            entry.body = null;
            bodies--;
            if (entry.type != RigidBody.Type.STATIC) {
                moving--;
            }
        }
        byEntity.remove(entry.entity);
        entries.removeValue(entry, true);
    }

    /** Reads the entity's world pose into {@link #position} and {@link #rotation}; false if it is no valid pose. */
    private boolean readPose(Entry entry) {
        Transform t = entry.transform;
        if (t.getParent() == World.NONE) {
            position.set(t.position);
            rotation.set(t.rotation);
        } else {
            world.transforms().getWorldPosition(entry.entity, position);
            world.transforms().getWorldRotation(entry.entity, rotation);
        }
        float length = rotation.len2();
        if (!finite(position) || !Float.isFinite(length)) {
            if (entry.body != null && !entry.warnedNumbers) {
                entry.warnedNumbers = true;
                LOG.error(name(entry.entity) + " has a Transform with numbers that are not finite: position " + position
                        + ", rotation " + rotation + "; its body stays where it is (logged once)");
            }
            return false;
        }
        if (length < 1e-12f) {
            rotation.idt();
        } else if (Math.abs(length - 1f) > 1e-6f) {
            rotation.nor();
        }
        return true;
    }

    /**
     * Remembers the pose just read as the one the body has. A dynamic body without a parent is compared with its raw
     * transform, as that needs no reading; every other one with the pose in the world.
     */
    private void remember(Entry entry) {
        Transform t = entry.transform;
        boolean raw = entry.type == RigidBody.Type.DYNAMIC && t.getParent() == World.NONE;
        entry.position.set(raw ? t.position : position);
        entry.rotation.set(raw ? t.rotation : rotation);
    }

    /** The scale in the world; exact unless a parent with an uneven scale is turned. */
    private void readScale(Transform t) {
        scale.set(t.scale);
        for (int p = t.getParent(); p != World.NONE;) {
            Transform parent = world.get(p, Transform.class);
            scale.scl(parent.scale);
            p = parent.getParent();
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    private PhysicsScene scene() {
        if (scene == null) {
            throw new IllegalStateException("This Physics is disposed; its scene has ended");
        }
        return scene;
    }

    /** The entity's entry, made now if its component is new; null without the components. */
    private Entry find(int entity) {
        if (!world.isAlive(entity)) {
            return null;
        }
        RigidBody component = world.get(entity, RigidBody.class);
        Transform transform = component == null ? null : world.get(entity, Transform.class);
        if (transform == null) {
            return null;
        }
        Entry entry = byEntity.get(entity);
        if (entry != null && entry.component == component) {
            return entry;
        }
        if (entry != null) {
            detach(entry);
        }
        return attach(entity, component, transform);
    }

    /** The entry of an entity that must have a body. */
    private Entry entry(int entity, String call) {
        scene();
        Entry entry = find(entity);
        if (entry == null || entry.body == null) {
            throw new IllegalArgumentException(call + "(): " + name(entity) + " has no physics body: "
                    + why(entity, entry));
        }
        if (!hasSystem && !stepped && !warnedNoSystem && frame() > madeInFrame + 1) {
            warnedNoSystem = true;
            LOG.warn("Bodies do not move: no PhysicsSystem was made for this Physics "
                    + "(world.addSystem(new PhysicsSystem(world, physics)))");
        }
        return entry;
    }

    private String why(int entity, Entry entry) {
        if (entry != null) {
            return entry.rejected;
        }
        if (!world.isAlive(entity)) {
            return "the entity does not exist (any more)";
        }
        if (world.get(entity, RigidBody.class) != null) {
            return "it has a RigidBody and no Transform";
        }
        return "it has no RigidBody. One that a running system adds is there only after that system: set startVelocity "
                + "and startSpin for its first movement";
    }

    /** The entry of a dynamic body, or null for the types that are not pushed. */
    private Entry pushed(int entity, String call, float x, float y, float z) {
        Entry entry = entry(entity, call);
        numbers(call, x, y, z);
        return entry.type == RigidBody.Type.DYNAMIC ? entry : null;
    }

    private static void numbers(String what, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
            throw new IllegalArgumentException(what + ": (" + x + ", " + y + ", " + z + ") is not finite");
        }
    }

    private static boolean finite(Vector3 v) {
        return Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z);
    }

    private static boolean same(Vector3 a, Vector3 b) {
        return a.x == b.x && a.y == b.y && a.z == b.z;
    }

    private static boolean same(Quaternion a, Quaternion b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.w == b.w;
    }

    private String name(int entity) {
        String name = world.name(entity);
        return name == null ? "entity " + entity : "entity " + entity + " (" + name + ")";
    }

    private static long frame() {
        return Gdx.graphics == null ? 0L : Gdx.graphics.getFrameId();
    }
}
