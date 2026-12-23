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
import dev.ember3d.event.EventBus;
import dev.ember3d.physics.internal.BodyData;
import dev.ember3d.physics.internal.PhysicsScene;
import dev.ember3d.physics.internal.SceneQueries;
import dev.ember3d.physics.internal.ShapeData;
import java.util.Objects;

/**
 * The bodies of one world (F3-060): makes one for every entity with a {@link RigidBody} and a {@code Transform}, moves
 * them, and lets games push them.
 *
 * <pre>{@code
 * Physics physics = new Physics(world(), context.assets(), context.events());
 * world().addSystem(new PhysicsSystem(world(), physics));   // steps it, and frees it when the scene ends
 *
 * if (physics.raycast(muzzle, direction, 50f, mask, shooter, hit)) {   // the first body a shot meets
 *     physics.addImpulseAt(hit.entity, push.x, push.y, push.z, hit.point.x, hit.point.y, hit.point.z);
 * }
 * }</pre>
 *
 * <ul>
 *   <li>A <b>dynamic</b> body writes its entity's {@code Transform} while it is awake. If the game changes the
 *       transform, the body moves there, wakes and keeps its velocity; use {@code teleport} so the jump is not
 *       blended.</li>
 *   <li>A <b>kinematic</b> body goes where its {@code Transform} says within the next step and pushes what is in its
 *       way. After {@code teleport} it is placed there without pushing.</li>
 *   <li>A <b>static</b> body is read once: call {@link #refresh} after moving it.</li>
 *   <li>A <b>trigger</b> ({@link RigidBody#trigger}) is a zone and no body: it reports what is in it.</li>
 *   <li>A {@link Joint} holds a body to another one or to the world, and a {@link PathMover} moves a kinematic one
 *       along its way (F3-063).</li>
 *   <li>{@link Water} lifts and slows the bodies in it (F3-082).</li>
 *   <li>A {@link CapsuleBody} is moved by the game with {@link #moveCapsule}: the body of a character (F3-064).</li>
 * </ul>
 *
 * <p><b>Rays, casts and overlaps</b> (F3-061) find the bodies whose layer is in {@code mask} (bit
 * {@code 1 << layer}), as they were after the last step; the bodies' own masks are not asked. Meshes are hit from both
 * sides, but have no inside. {@code ignore} is an entity to leave out, or {@code World.NONE}. Casts of shapes make
 * about 400 bytes of garbage each.
 *
 * <p><b>Events</b> are queued during the step and handled after it: {@code TriggerEntered}, {@code TriggerExited},
 * {@link BodiesHit}, {@link EnteredWater}, {@link LeftWater} and {@link PathMoverArrived}. When the scene ends nothing is sent.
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
    /** From this many new bodies in one step, or static ones since the last time, the search is set up anew. */
    private static final int MANY = 64;
    static final String NO_DYNAMIC_TRIGGER =
            "RigidBody.type DYNAMIC is not for a trigger, which would fall through everything; use STATIC, or "
                    + "KINEMATIC to follow the Transform";
    /** The limits of a cast in metres: the library cannot cast over no distance, and is not exact over a huge one. */
    private static final float SHORTEST = 1e-5f;
    private static final float LONGEST = 1e5f;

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
        /** Set for a trigger, which has no body. */
        Zones.Zone zone;
        /** The last overlap that found it, so it is listed once. */
        int found;
        /** A kinematic body that has its velocity for the coming step already: {@link Physics#prepare}. */
        boolean sent;
        /** Set for the inner body of a capsule, which is in {@link #byIndex} only. */
        Capsules.Held capsule;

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
    /** {@link PhysicsConfig#maxRagdolls}. */
    final int maxRagdolls;
    private float gravityX;
    private float gravityY;
    private float gravityZ;
    /** Null once disposed. */
    private PhysicsScene scene;
    private final IntMap<Entry> byEntity = new IntMap<>();
    private final Array<Entry> entries = new Array<>(false, 64);
    /** The entry of each body by the physics library's number, to go through the awake ones only. */
    private final Entry[] byIndex;
    /** The same as entity numbers. */
    private final int[] entityByIndex;
    /** Null: nothing is reported. */
    private final EventBus events;
    private final Zones zones;
    private final Joints joints;
    private final Movers movers;
    private final Capsules capsules;
    private final Waters waters;
    /** The platforms were moved for the coming step: a capsule asked how fast they will be. */
    private boolean prepared;
    private final Vector3 path = new Vector3();
    private final Quaternion turn = new Quaternion();
    private int search;
    private boolean warnedNoEvents;
    private final BodyData data = new BodyData();
    private final Vector3 position = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Vector3 scale = new Vector3();
    private int bodies;
    private int moving;
    /** Static bodies made since the search was last set up. */
    private int unsorted;
    private int stamp;
    private boolean hasSystem;
    private boolean stepped;
    private boolean warnedNoSystem;
    private final long madeInFrame = frame();

    /** Physics with the default settings, for bodies without model shapes; without events. */
    public Physics(World world) {
        this(new PhysicsConfig(), world, null, null);
    }

    /** For bodies without model shapes; without events. */
    public Physics(World world, PhysicsConfig config) {
        this(config, world, null, null);
    }

    /**
     * Physics with the default settings.
     *
     * @param assets gives the models of {@code HULL} and {@code MESH} bodies
     * @param events gets the events of triggers and hits
     * @throws IllegalStateException if the physics library does not load, for example below Android 10
     */
    public Physics(World world, Assets assets, EventBus events) {
        this(world, assets, events, new PhysicsConfig());
    }

    /**
     * @param assets gives the models of {@code HULL} and {@code MESH} bodies
     * @param events gets the events of triggers and hits
     * @throws IllegalStateException if the physics library does not load, for example below Android 10
     */
    public Physics(World world, Assets assets, EventBus events, PhysicsConfig config) {
        this(config, world, Objects.requireNonNull(assets, "assets"), Objects.requireNonNull(events, "events"));
    }

    /** For the others and tests: {@code assets} and {@code events} may be null. */
    Physics(PhysicsConfig config, World world, Assets assets, EventBus events) {
        this.events = events;
        zones = new Zones(events);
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
        if (config.maxRagdolls < 1) {
            throw new IllegalArgumentException("PhysicsConfig.maxRagdolls must be at least 1, not " + config.maxRagdolls);
        }
        maxRagdolls = config.maxRagdolls;
        byIndex = new Entry[maxBodies];
        entityByIndex = new int[maxBodies];
        shapes = new ShapeReader(assets);
        family = world.family(RigidBody.class, Transform.class);
        joints = new Joints(world, this);
        movers = new Movers(world, this, events);
        capsules = new Capsules(world, this);
        waters = new Waters(world, events);
        scene = new PhysicsScene(maxBodies, maxMovingBodies);
        gravityX = config.gravity.x;
        gravityY = config.gravity.y;
        gravityZ = config.gravity.z;
        scene.setGravity(config.gravity.x, config.gravity.y, config.gravity.z);
    }

    // ---- moving bodies ------------------------------------------------------------------------------------------

    /** Metres per second squared. Wakes every body. */
    public void setGravity(float x, float y, float z) {
        numbers("setGravity", x, y, z);
        scene().setGravity(x, y, z);
        gravityX = x;
        gravityY = y;
        gravityZ = z;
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

    // ---- rays, casts, overlaps ----------------------------------------------------------------------------------

    /** The first body along a ray; see {@link #raycast(Vector3, Vector3, float, int, int, CastHit)}. */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, int mask, CastHit out) {
        return raycast(from, direction, maxDistance, mask, World.NONE, out);
    }

    /**
     * Finds the first body along a ray and writes it into {@code out}; false if there is none.
     *
     * @param direction   of any length; with length 0 nothing is found
     * @param maxDistance in metres; more than 100 km counts as that
     * @param ignore      an entity the ray passes through, such as the shooter, or {@code World.NONE}
     */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, int mask, int ignore, CastHit out) {
        if (!prepare("raycast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            scene.queries.ignore(body(ignore));
            index = scene.queries.ray(from, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /** Finds the first body a ball touches when its centre moves from {@code from}. */
    public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float maxDistance, int mask, int ignore,
            CastHit out) {
        size("sphereCast", "radius", radius);
        if (!prepare("sphereCast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            scene.queries.ignore(body(ignore));
            index = scene.queries.castBall(from, radius, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /** The same, past every entity in {@code ignore}: what a shot has gone through already (F3-084). */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, int mask, IntArray ignore,
            CastHit out) {
        if (!prepare("raycast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            ignore(ignore);
            index = scene.queries.ray(from, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /** The same, past every entity in {@code ignore} (F3-084). */
    public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float maxDistance, int mask,
            IntArray ignore, CastHit out) {
        size("sphereCast", "radius", radius);
        if (!prepare("sphereCast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            ignore(ignore);
            index = scene.queries.castBall(from, radius, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /** Finds the first body a box touches when its centre moves from {@code from}; {@code rotation} may be null. */
    public boolean boxCast(Vector3 from, Vector3 halfExtents, Quaternion rotation, Vector3 direction,
            float maxDistance, int mask, int ignore, CastHit out) {
        sizes("boxCast", halfExtents);
        turn("boxCast", rotation);
        if (!prepare("boxCast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            scene.queries.ignore(body(ignore));
            index = scene.queries.castBox(from, halfExtents, turn, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /**
     * Finds the first body a capsule along Y touches when its centre moves from {@code from}; {@code height} is the
     * whole height with both round ends, {@code rotation} null: upright. The last few sizes are kept, so calls with
     * ever new sizes are slower.
     */
    public boolean capsuleCast(Vector3 from, float radius, float height, Quaternion rotation, Vector3 direction,
            float maxDistance, int mask, int ignore, CastHit out) {
        size("capsuleCast", "radius", radius);
        size("capsuleCast", "height", height);
        turn("capsuleCast", rotation);
        if (!prepare("capsuleCast", from, direction, maxDistance, out)) {
            return false;
        }
        int index;
        do {
            scene.queries.ignore(body(ignore));
            index = scene.queries.castCapsule(from, radius, height, turn, path, mask);
        } while (gone(index));
        return result(index, out);
    }

    /** Finds the bodies that overlap a ball: clears {@code out}, adds each entity once, returns how many. */
    public int overlapSphere(Vector3 centre, float radius, int mask, IntArray out) {
        place("overlapSphere", centre, out);
        size("overlapSphere", "radius", radius);
        return list(scene.queries.overlapBall(centre, radius, mask), out);
    }

    /** Finds the bodies that overlap a box; {@code rotation} null: not turned. */
    public int overlapBox(Vector3 centre, Vector3 halfExtents, Quaternion rotation, int mask, IntArray out) {
        place("overlapBox", centre, out);
        sizes("overlapBox", halfExtents);
        turn("overlapBox", rotation);
        return list(scene.queries.overlapBox(centre, halfExtents, turn, mask), out);
    }

    /** Finds the bodies that overlap a capsule along Y of a whole height; {@code rotation} null: upright. */
    public int overlapCapsule(Vector3 centre, float radius, float height, Quaternion rotation, int mask,
            IntArray out) {
        place("overlapCapsule", centre, out);
        size("overlapCapsule", "radius", radius);
        size("overlapCapsule", "height", height);
        turn("overlapCapsule", rotation);
        return list(scene.queries.overlapCapsule(centre, radius, height, turn, mask), out);
    }

    /**
     * Writes the entities a trigger held after the last step into {@code out} (cleared first) and returns how many;
     * none for an entity that is no trigger.
     */
    public int inside(int trigger, IntArray out) {
        Objects.requireNonNull(out, "out");
        scene();
        out.clear();
        Entry entry = byEntity.get(trigger);
        if (entry != null && entry.zone != null) {
            out.addAll(entry.zone.inside);
        }
        return out.size;
    }

    /**
     * Finds the {@link Water} around a point in the world and writes it into {@code out}; false if the point is dry.
     * Where waters overlap, the one with the highest surface. Water that was added or moved counts from the next step
     * on.
     */
    public boolean waterAt(float x, float y, float z, WaterHit out) {
        return waterOver(x, y, y, z, out);
    }

    /**
     * Finds the water over a place on the ground: the one with the highest surface above {@code bottom} that reaches
     * below {@code top}; {@code out.depth} is measured from {@code bottom}. For ground that lies below the water's box.
     */
    public boolean waterOver(float x, float bottom, float top, float z, WaterHit out) {
        Objects.requireNonNull(out, "out");
        numbers("waterOver", x, bottom, z);
        scene();
        return waters.find(x, bottom, top, z, out);
    }

    /** Checks a cast and sets {@link #path}; false if it cannot hit anything. */
    private boolean prepare(String call, Vector3 from, Vector3 direction, float maxDistance, CastHit out) {
        place(call, from, out);
        if (!Float.isFinite(direction.x) || !Float.isFinite(direction.y) || !Float.isFinite(direction.z)) {
            throw new IllegalArgumentException(call + ": direction " + direction + " is not finite");
        }
        if (!(maxDistance >= 0f)) {
            throw new IllegalArgumentException(call + ": maxDistance is " + maxDistance + " and must be 0 or more");
        }
        float largest = Math.max(Math.abs(direction.x), Math.max(Math.abs(direction.y), Math.abs(direction.z)));
        if (largest == 0f) {
            return false;
        }
        path.set(direction.x / largest, direction.y / largest, direction.z / largest).nor()
                .scl(MathUtils.clamp(maxDistance, SHORTEST, LONGEST));
        return true;
    }

    private void place(String call, Vector3 at, Object out) {
        Objects.requireNonNull(out, "out");
        numbers(call, at.x, at.y, at.z);
        scene();
    }

    private static void size(String call, String name, float value) {
        if (!(value > 0f) || !Float.isFinite(value)) {
            throw new IllegalArgumentException(call + ": " + name + " is " + value + " and must be above 0");
        }
    }

    private static void sizes(String call, Vector3 halfExtents) {
        size(call, "halfExtents.x", halfExtents.x);
        size(call, "halfExtents.y", halfExtents.y);
        size(call, "halfExtents.z", halfExtents.z);
    }

    /** Sets {@link #turn}. */
    private void turn(String call, Quaternion rotation) {
        if (rotation == null) {
            turn.idt();
            return;
        }
        float length = rotation.len2();
        if (!(length > 1e-12f) || !Float.isFinite(length)) {
            throw new IllegalArgumentException(call + ": " + rotation + " is not a rotation");
        }
        turn.set(rotation).nor();
    }

    private void ignore(IntArray entities) {
        boolean any = false;
        for (int i = 0; i < entities.size; i++) {
            PhysicsScene.Body body = body(entities.get(i));
            if (body == null) {
                continue;
            }
            if (any) {
                scene.queries.ignoreToo(body);
            } else {
                scene.queries.ignore(body);
            }
            any = true;
        }
        if (!any) {
            scene.queries.ignore(null);
        }
    }

    private PhysicsScene.Body body(int entity) {
        Entry entry = entity == World.NONE ? null : byEntity.get(entity);
        return entry != null ? entry.body : entity == World.NONE ? null : capsules.inner(entity);
    }

    /**
     * Whether the body found belongs to an entity that was destroyed, or lost its component, since the last step. It
     * is taken away then, and the caller asks again.
     */
    private boolean gone(int index) {
        if (index < 0 || current(byIndex[index])) {
            return false;
        }
        if (byIndex[index].capsule != null) {
            capsules.remove(byIndex[index].capsule, scene, true);
        } else {
            detach(byIndex[index]);
        }
        return true;
    }

    private boolean current(Entry entry) {
        if (entry.capsule != null) {
            return capsules.current(entry.capsule);
        }
        return world.isAlive(entry.entity) && world.get(entry.entity, RigidBody.class) == entry.component
                && world.get(entry.entity, Transform.class) != null;
    }

    private boolean result(int index, CastHit out) {
        if (index < 0) {
            return false;
        }
        out.entity = entityByIndex[index];
        out.distance = path.len() * scene.queries.fraction;
        if (out.distance <= SHORTEST) {
            out.distance = 0f;
        }
        out.point.set(scene.queries.point);
        out.normal.set(scene.queries.normal);
        return true;
    }

    private int list(int found, IntArray out) {
        out.clear();
        search++;
        for (int i = 0; i < found; i++) {
            Entry entry = byIndex[scene.queries.found(i)];
            if (entry.found != search && current(entry)) {
                out.add(entry.entity);
            }
            entry.found = search;
        }
        return out.size;
    }

    // ---- capsules -----------------------------------------------------------------------------------------------

    /**
     * Moves a {@link CapsuleBody} by its velocity for {@code delta} seconds, along everything in its way, and writes
     * what it met into {@code out} and its place into the {@code Transform}. Call it once each fixed step, before the
     * {@link PhysicsSystem}; gravity is part of the velocity.
     *
     * @param velocity metres per second
     * @param stick    true on the ground: the velocity is then relative to what it stands on, which carries it, and it
     *                 keeps to the ground down slopes and steps. False in the air and to leave the ground
     * @throws IllegalArgumentException if the entity has no capsule, with the reason, or a number is not finite
     */
    public void moveCapsule(int entity, Vector3 velocity, boolean stick, float delta, CapsuleMove out) {
        moveCapsule(entity, velocity, stick, delta, World.NONE, out);
    }

    /**
     * The same, going through one body.
     *
     * @param ignore an entity it passes through, such as a moving ledge it holds on to: that is moved only in the
     *               physics step after this and would be in the way; or {@code World.NONE}
     */
    public void moveCapsule(int entity, Vector3 velocity, boolean stick, float delta, int ignore, CapsuleMove out) {
        Objects.requireNonNull(out, "out");
        numbers("moveCapsule", velocity.x, velocity.y, velocity.z);
        size("moveCapsule", "delta", delta);
        scene();
        prepare(delta);
        capsules.move(capsule(entity, "moveCapsule"), velocity, stick, gravityY, fallLimit, delta, body(ignore), out,
                scene);
        zones.lookAgain();
    }

    /** Whether the entity has a capsule, or gets one for its {@link CapsuleBody} now. */
    public boolean hasCapsule(int entity) {
        Capsules.Held held = capsules.find(entity, scene());
        return held != null && held.capsule != null;
    }

    /** Whether a {@link CapsuleBody} has room with its feet at a place; bodies in its {@code mask} count. */
    public boolean capsuleFits(int entity, Vector3 feet) {
        numbers("capsuleFits", feet.x, feet.y, feet.z);
        scene();
        return capsules.fits(capsule(entity, "capsuleFits"), feet);
    }

    /**
     * Makes the entity's capsule so many metres high, with its feet where they are (F3-127): crouching and standing up.
     * Its {@link CapsuleBody#height} is changed too.
     *
     * @return false, and nothing changes, if a taller one has no room there
     * @throws IllegalArgumentException if it would be lower than twice its radius
     */
    public boolean setCapsuleHeight(int entity, float height) {
        scene();
        return capsules.setHeight(capsule(entity, "setCapsuleHeight"), height, scene);
    }

    /** The radius of the entity's capsule in metres, with the scale of its {@code Transform}. */
    public float capsuleRadius(int entity) {
        scene();
        return capsule(entity, "capsuleRadius").radius;
    }

    /** The height of the entity's capsule in metres, with the scale of its {@code Transform}. */
    public float capsuleHeight(int entity) {
        scene();
        return capsule(entity, "capsuleHeight").height;
    }

    /** The layers that the entity's capsule collides with, as they are in its {@link CapsuleBody} now. */
    public int capsuleMask(int entity) {
        scene();
        capsule(entity, "capsuleMask");
        return world.get(entity, CapsuleBody.class).mask;
    }

    /** The steepest ground in degrees that the entity's capsule stands on. */
    public float capsuleMaxSlope(int entity) {
        scene();
        return capsule(entity, "capsuleMaxSlope").slope;
    }

    /**
     * Lets a capsule fall through the {@link RigidBody#oneWay} body it stands on; the next {@link #moveCapsule} must
     * not stick to the ground. False if it stands on none.
     */
    public boolean dropThrough(int entity) {
        scene();
        return capsules.drop(capsule(entity, "dropThrough"));
    }

    /**
     * Where a point in the world is on a body, to find it again with {@link #placeAhead} after the body moved and
     * turned. In metres along the body's own axes; its scale is left out.
     */
    public Vector3 toBody(int body, Vector3 point, Vector3 out) {
        scene.readPose(entry(body, "toBody").body);
        turn.set(scene.qx, scene.qy, scene.qz, scene.qw).conjugate();
        return turn.transform(out.set(point).sub(scene.x, scene.y, scene.z));
    }

    /**
     * Where a point of a body (from {@link #toBody}) will be in the world after the coming step of {@code delta}
     * seconds. Platforms are moved for that step now, so call it from the fixed step only. What holds on to a body
     * moves with it this way and not a step behind (F3-065).
     */
    public Vector3 placeAhead(int body, Vector3 local, float delta, Vector3 out) {
        size("placeAhead", "delta", delta);
        scene();
        prepare(delta);
        Entry entry = entry(body, "placeAhead");
        if (entry.type == RigidBody.Type.DYNAMIC) {
            scene.readPose(entry.body);
            turn.set(scene.qx, scene.qy, scene.qz, scene.qw).transform(out.set(local)).add(scene.x, scene.y, scene.z);
            scene.readVelocityAt(entry.body, out.x, out.y, out.z);
            return out.add(scene.x * delta, scene.y * delta, scene.z * delta);
        }
        return entry.rotation.transform(out.set(local)).add(entry.position);   // where it is sent to
    }

    /** Whether a capsule with its feet at this height goes through the body because it is one-way. */
    boolean passes(int entity, float feet) {
        Entry entry = byEntity.get(entity);
        if (entry == null || entry.body == null || !entry.component.oneWay) {
            return false;
        }
        scene.readBounds(entry.body);
        return scene.qy > feet;
    }

    /** The world it moves. */
    public World world() {
        return world;
    }

    /** Whether a {@link PhysicsSystem} was made for it: systems that move things must be added before that one. */
    public boolean hasSystem() {
        return hasSystem;
    }

    private Capsules.Held capsule(int entity, String call) {
        Capsules.Held held = capsules.find(entity, scene);
        if (held == null || held.capsule == null) {
            throw new IllegalArgumentException(call + "(): " + name(entity) + " has no capsule: "
                    + (held != null ? held.rejected : !world.isAlive(entity) ? "the entity does not exist (any more)"
                    : "it needs a CapsuleBody and a Transform"));
        }
        return held;
    }

    /**
     * Moves the platforms for the coming step and gives kinematic bodies their velocity, so a capsule goes with the
     * one it stands on and not a step behind it.
     */
    private void prepare(float delta) {
        if (prepared) {
            return;
        }
        sync();
        movers.move(delta);
        prepared = true;
        for (int i = 0; i < entries.size; i++) {
            Entry entry = entries.get(i);
            if (entry.type == RigidBody.Type.KINEMATIC && entry.body != null) {
                move(entry, delta);
            }
        }
        capsules.measureBoards(scene);
    }

    void capsuleAdded(Capsules.Held held) {
        PhysicsScene.Body body = held.capsule.inner;
        Entry entry = new Entry(held.entity);
        entry.type = RigidBody.Type.KINEMATIC;
        entry.body = body;
        entry.capsule = held;
        byIndex[body.index] = entry;
        entityByIndex[body.index] = held.entity;
        zones.lookAgain();
    }

    void capsuleRemoved(Capsules.Held held) {
        byIndex[held.capsule.inner.index] = null;
        zones.lookAgain();
    }

    /** Why another capsule cannot be made, or null. */
    String noRoom() {
        return bodies + capsules.count() >= maxBodies
                ? "there are already " + maxBodies + " bodies; raise PhysicsConfig.maxBodies" : null;
    }

    /** The entity of the body with this index, or {@code World.NONE}. */
    int entityAt(int index) {
        return index < 0 || byIndex[index] == null ? World.NONE : entityByIndex[index];
    }

    /** The body with this index; null for a capsule. */
    PhysicsScene.Body bodyAt(int index) {
        Entry entry = index < 0 ? null : byIndex[index];
        return entry == null || entry.capsule != null ? null : entry.body;
    }

    boolean kinematicAt(int index) {
        return bodyAt(index) != null && byIndex[index].type == RigidBody.Type.KINEMATIC;
    }

    void pointVelocity(int index, float x, float y, float z, Vector3 out) {
        scene.readVelocityAt(bodyAt(index), x, y, z);
        out.set(scene.x, scene.y, scene.z);
    }

    // ---- asking -------------------------------------------------------------------------------------------------

    /** Kilograms; 0 for static and kinematic bodies. */
    public float getMass(int body) {
        return entry(body, "getMass").body.mass;
    }

    /** Whether the entity has a body, or gets one for its {@code RigidBody} now. False for a trigger. */
    public boolean hasBody(int entity) {
        scene();
        Entry entry = find(entity);
        return entry != null && entry.body != null;
    }

    /** Whether the body is being moved; bodies at rest fall asleep after a moment. Static bodies are never awake. */
    public boolean isAwake(int body) {
        return scene.awake(entry(body, "isAwake").body);
    }

    /**
     * Where the entity's {@link Joint} is now. HINGE: degrees from the start, turning around the axis by the right hand
     * rule; SLIDER: metres along the axis from the start; DISTANCE: metres between the two ends; SWING_TWIST: metres
     * the two sides of the joint have come apart (0 while it holds); FIXED: 0.
     *
     * @throws IllegalArgumentException if the entity has no joint, with the reason
     */
    public float getJointPosition(int joint) {
        return joints.position(joint, scene());
    }

    /** Wakes a sleeping body; a touch by a moving body does that too. */
    public void wake(int body) {
        scene.wake(entry(body, "wake").body);
    }

    /**
     * Makes the body anew from its {@code RigidBody} and {@code Transform}: call it after changing the component, or
     * after moving or scaling a static body. A dynamic body keeps its velocity and spin.
     *
     * <p>The entity's {@link Joint} and {@link PathMover} are made anew from their components too. They keep the start
     * they count from, as do joints that hold the body to others. A {@link CapsuleBody} is made anew where it is. Does
     * nothing for an entity without any of them.
     */
    public void refresh(int entity) {
        scene();
        refreshBody(entity);
        joints.refresh(entity, scene);
        joints.sync(scene);
        movers.refresh(entity);
        capsules.refresh(entity, scene);
    }

    private void refreshBody(int entity) {
        RigidBody component = world.isAlive(entity) ? world.get(entity, RigidBody.class) : null;
        Transform transform = component == null ? null : world.get(entity, Transform.class);
        if (transform == null) {
            return;   // a body that is left over goes at the next step
        }
        Entry entry = byEntity.get(entity);
        if (entry != null && entry.zone != null) {
            // What it holds stays in it if it still is a zone, so nothing is reported twice.
            Zones.Zone old = entry.zone;
            entry.zone = null;
            zones.remove(old, scene);
            detach(entry);
            Entry made = attach(entity, component, transform);
            if (made.zone != null) {
                made.zone.inside = old.inside;
            } else {
                zones.leave(old);
            }
            return;
        }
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

    /** Bodies of all types; triggers are none. */
    public int bodyCount() {
        return bodies;
    }

    /** Dynamic and kinematic bodies that are awake; every {@link CapsuleBody} counts too, as it never sleeps. */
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
        if (!prepared) {
            movers.move(delta);   // before the bodies follow their transforms
        }
        prepared = false;
        capsules.follow(scene);
        if (many || unsorted >= MANY) {
            sort();
        }
        for (int i = 0; i < entries.size; i++) {
            Entry entry = entries.get(i);
            if (entry.zone != null && entry.type == RigidBody.Type.KINEMATIC) {
                moveZone(entry);
            }
            if (entry.body == null) {
                continue;
            }
            if (entry.type == RigidBody.Type.DYNAMIC) {
                followGame(entry);
            } else if (entry.type == RigidBody.Type.KINEMATIC) {
                move(entry, delta);
            }
        }
        waters.sync(scene);   // before the question below: bodies wake when their water changes
        boolean moves = scene.awakeCount() > 0;
        if (moves) {   // else everything sleeps, and a step would change nothing
            moveBodies(delta);
        }
        zones.update(scene, entityByIndex, moves);
        if (!waters.idle()) {
            capsules.wade(waters, delta);
        }
    }

    /**
     * Makes the bodies, joints and movers of all components added since the last step, and prepares the search for
     * rays and pairs (F3-062). The next step would do it too: call this after loading a level, so the time it takes
     * (hulls and meshes most of all) falls into the loading and not into the first frame.
     */
    public void makeBodies() {
        scene();
        if (sync() || unsorted > 0) {
            sort();
        }
    }

    /**
     * As {@link #makeBodies()} without preparing the search, for a level made in steps while it is played (F3-094): the
     * bodies are found meanwhile, only slower. Call {@link #makeBodies()} once at the end.
     */
    public void makeBodiesUnsorted() {
        scene();
        sync();
    }

    private void sort() {
        scene.optimize();
        unsorted = 0;
    }

    private void moveBodies(float delta) {
        if (!waters.idle()) {
            for (int i = 0; i < entries.size; i++) {
                Entry entry = entries.get(i);
                if (entry.type == RigidBody.Type.DYNAMIC && entry.body != null && scene.awake(entry.body)) {
                    waters.push(entry.entity, entry.body, entry.position, gravityX, gravityY, gravityZ, delta, scene);
                }
            }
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
        if (events != null) {
            queueHits();
        }
    }

    private void queueHits() {
        for (int i = 0; i < scene.hitCount(); i++) {
            int one = scene.hitFirst(i);
            int two = scene.hitSecond(i);
            float speed = scene.hitNumber(i, 6);
            int a = entityByIndex[one];
            int b = entityByIndex[two];
            float side = -1f;   // the normal goes from the first to the second, the event's from b to a
            if (asked(two, speed) && (!asked(one, speed) || b < a)) {
                int swap = a;
                a = b;
                b = swap;
                side = 1f;
            }
            events.queue(new BodiesHit(a, b, scene.hitNumber(i, 0), scene.hitNumber(i, 1), scene.hitNumber(i, 2),
                    side * scene.hitNumber(i, 3), side * scene.hitNumber(i, 4), side * scene.hitNumber(i, 5), speed));
        }
    }

    private boolean asked(int index, float speed) {
        return scene.asked(index) > 0f && speed >= scene.asked(index);
    }

    /** Takes a zone to its entity's place. */
    private void moveZone(Entry entry) {
        entry.transform = world.get(entry.entity, Transform.class);
        if (readPose(entry) && !(same(position, entry.zone.position) && same(rotation, entry.zone.rotation))) {
            entry.zone.place(scene, position, rotation);
            zones.lookAgain();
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
        capsules.close(scene);
        zones.close(scene);
        entries.clear();
        byEntity.clear();
        bodies = 0;
        moving = 0;
        scene.close();
        scene = null;
    }

    /** For tests that move platforms for an hour. */
    Movers movers() {
        return movers;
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
        joints.sync(scene);
        movers.sync();
        capsules.sync(scene);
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
        } else if (entry.moving && !entry.sent) {
            scene.still(entry.body);
            entry.moving = false;
        }
        entry.sent = prepared;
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
            LOG.error(name(entity) + " gets no physics " + (component.trigger ? "zone: " : "body: ") + entry.rejected);
            return entry;
        }
        if (events == null && !warnedNoEvents && (entry.zone != null || component.hitSpeed > 0f)) {
            warnedNoEvents = true;
            LOG.warn(name(entity) + " has RigidBody." + (entry.zone != null ? "trigger" : "hitSpeed")
                    + ", and nothing will be reported, as this Physics has no events: "
                    + "new Physics(world, assets, events)");
        }
        if (entry.zone != null) {
            zones.add(entry.zone);
            return entry;
        }
        zones.lookAgain();
        bodies++;
        byIndex[entry.body.index] = entry;
        entityByIndex[entry.body.index] = entity;
        if (!(component.hitSpeed >= 0f) || !Float.isFinite(component.hitSpeed)) {
            LOG.error(name(entity) + " reports no hits: RigidBody.hitSpeed is " + component.hitSpeed
                    + " and must be 0 or more");
        } else if (component.hitSpeed > 0f && events != null) {
            scene.report(entry.body, component.hitSpeed);
        }
        if (entry.type != RigidBody.Type.STATIC) {
            moving++;
            entry.awake = true;
            entry.jumps = jumps(entry);
        } else {
            unsorted++;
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
        if (c.trigger) {
            return makeZone(entry);
        }
        if (c.oneWay && c.type == RigidBody.Type.DYNAMIC) {
            return "RigidBody.oneWay is not for a DYNAMIC body; use STATIC or KINEMATIC";
        }
        if (!(c.mass > 0f || c.density > 0f) || !Float.isFinite(c.density) || !Float.isFinite(c.mass)) {
            return "RigidBody.density is " + c.density + " and mass " + c.mass + "; one of them must be above 0";
        }
        if (bodies + capsules.count() >= maxBodies) {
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
        if (c.oneWay) {
            capsules.addBoard(entry.body, scene);
        }
        remember(entry);
        return null;
    }

    private String makeZone(Entry entry) {
        RigidBody c = entry.component;
        if (c.type == RigidBody.Type.DYNAMIC) {
            return NO_DYNAMIC_TRIGGER;
        }
        if (!readPose(entry)) {
            return "its Transform has a number that is not finite";
        }
        readScale(entry.transform);
        ShapeData shape = shapes.read(c, scale);
        if (shape == null) {
            return shapes.error;
        }
        SceneQueries.Zone made = scene.addZone(shape, c.layer, c.mask);
        if (made == null) {
            return scene.error;
        }
        entry.zone = new Zones.Zone(entry.entity, made);
        entry.zone.place(scene, position, rotation);
        return null;
    }

    private static float atLeast0(float value) {
        return value > 0f && Float.isFinite(value) ? value : 0f;
    }

    private void detach(Entry entry) {
        if (entry.zone != null) {
            zones.remove(entry.zone, scene);
            zones.leave(entry.zone);
            entry.zone = null;
        }
        if (!world.isAlive(entry.entity) || world.get(entry.entity, RigidBody.class) == null) {
            waters.forget(entry.entity);   // else it is only made anew, and is in the water still
        }
        if (entry.body != null) {
            zones.lookAgain();
            byIndex[entry.body.index] = null;
            if (entry.component.oneWay) {
                capsules.removeBoard(entry.body);
            }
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
            if ((entry.body != null || entry.zone != null) && !entry.warnedNumbers) {
                entry.warnedNumbers = true;
                LOG.error(name(entry.entity) + " has a Transform with numbers that are not finite: position " + position
                        + ", rotation " + rotation + "; it stays where it is (logged once)");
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
        worldScale(world, t, scale);
    }

    static void worldScale(World world, Transform t, Vector3 scale) {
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

    /** Lets the bodies of two entities pass through each other without a joint (F3-089); false if either has none. */
    boolean keepApart(int a, int b) {
        PhysicsScene.Body x = bodyOf(a);
        PhysicsScene.Body y = bodyOf(b);
        if (x == null || y == null) {
            return false;
        }
        scene.joints.keepApart(x, y);
        return true;
    }

    /** Undoes {@link #keepApart}; call it before either body goes. */
    void letMeet(int a, int b) {
        PhysicsScene.Body x = bodyOf(a);
        PhysicsScene.Body y = bodyOf(b);
        if (x != null && y != null) {
            scene.joints.letMeet(x, y);
        }
    }

    /** The entity's body, made now if it is new; null without one. */
    PhysicsScene.Body bodyOf(int entity) {
        Entry entry = find(entity);
        return entry == null ? null : entry.body;
    }

    /** Why the entity has no body. */
    String why(int entity) {
        return why(entity, find(entity));
    }

    private String why(int entity, Entry entry) {
        if (entry != null) {
            return entry.zone != null ? "it is a trigger, which is a zone and no body" : entry.rejected;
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

    static boolean finite(Vector3 v) {
        return Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z);
    }

    private static boolean same(Vector3 a, Vector3 b) {
        return a.x == b.x && a.y == b.y && a.z == b.z;
    }

    private static boolean same(Quaternion a, Quaternion b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.w == b.w;
    }

    String name(int entity) {
        return name(world, entity);
    }

    static String name(World world, int entity) {
        String name = world.name(entity);
        return name == null ? "entity " + entity : "entity " + entity + " (" + name + ")";
    }

    private static long frame() {
        return Gdx.graphics == null ? 0L : Gdx.graphics.getFrameId();
    }
}
