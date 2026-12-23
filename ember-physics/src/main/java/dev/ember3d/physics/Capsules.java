package dev.ember3d.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.internal.PhysicsScene;
import dev.ember3d.physics.internal.SceneCapsules;

/** The {@link CapsuleBody}s of a {@link Physics} (F3-064). */
final class Capsules {

    private static final Log LOG = Log.get("physics");

    /** How near a surface counts as touched, in metres. */
    private static final float TOUCH = 0.015f;
    /** A surface whose normal rises or falls less than this is a wall, and one that falls more a ceiling. */
    private static final float WALL = 0.5f;
    /** Pressed in by this share of the radius it is crushed. */
    private static final float CRUSHED = 0.3f;
    /** m/s² it can give to the heaviest body it pushes; lighter ones are quicker. */
    private static final float PUSH = 10f;
    private static final float LEAST_SPEED = 1e-3f;
    /** A body that comes faster than this (m/s) hits it first and is pushed afterwards. */
    private static final float COMES = -0.5f;
    /** How far behind the edge of a step its top is looked at, in metres. */
    private static final float BEHIND = 0.02f;
    private static final Vector3 DOWN = new Vector3(0f, -1f, 0f);
    /** Feet this far below the top of a one-way body still stand on it, in metres. */
    private static final float SUNK = 0.03f;
    /** How long a capsule that drops goes through one-way bodies, and how far below the one it left they still count. */
    private static final float DROPS = 0.2f;
    private static final float DROPS_BELOW = 0.1f;

    /** A body with {@link RigidBody#oneWay}, with the box around it at the start of the step. */
    static final class Board {
        final PhysicsScene.Body body;
        float minX;
        float minZ;
        float maxX;
        float maxZ;
        float top;
        /** How fast it rises in this step, in m/s. */
        float rises;

        Board(PhysicsScene.Body body) {
            this.body = body;
        }
    }

    /** One entity's capsule. */
    static final class Held {
        final int entity;
        final CapsuleBody component;
        /** Null when it was rejected for {@link #rejected}. */
        SceneCapsules.Capsule capsule;
        String rejected;
        float radius;
        float height;
        float slope;
        /** The world position it has, as last written or read. */
        final Vector3 position = new Vector3();
        /** Where its feet were after the last step, to know how fast it comes into water (F3-082). */
        final Vector3 before = new Vector3(Float.NaN, 0f, 0f);
        /** The kinematic body it stood on after the last move, and that body's entity. */
        int groundIndex = -1;
        int groundEntity = World.NONE;
        boolean warnedNumbers;
        int stamp;
        /** The one-way body it stood on after the last move, or null. */
        Board board;
        /** Seconds it still goes through the body it {@link #dropped} through and others from {@link #dropTop} up. */
        float drops;
        Board dropped;
        float dropTop;

        Held(int entity, CapsuleBody component) {
            this.entity = entity;
            this.component = component;
        }
    }

    private final World world;
    private final Physics physics;
    private final Family family;
    private final IntMap<Held> byEntity = new IntMap<>();
    private final Array<Held> all = new Array<>(false, 8);
    private int stamp;
    private final Vector3 position = new Vector3();
    private final Vector3 stands = new Vector3();
    private final Vector3 scale = new Vector3();
    private final Vector3 asked = new Vector3();
    private final Vector3 other = new Vector3();
    private final CastHit under = new CastHit();
    private final IntArray found = new IntArray();
    private final Array<Board> boards = new Array<>(false, 8);

    Capsules(World world, Physics physics) {
        this.world = world;
        this.physics = physics;
        family = world.family(CapsuleBody.class, Transform.class);
    }

    int count() {
        return all.size;
    }

    // ---- making -------------------------------------------------------------------------------------------------

    void sync(PhysicsScene scene) {
        stamp++;
        IntArray members = family.entities();
        for (int i = 0; i < members.size; i++) {
            find(members.get(i), scene).stamp = stamp;
        }
        if (all.size > members.size) {
            for (int i = all.size - 1; i >= 0; i--) {
                if (all.get(i).stamp != stamp) {
                    remove(all.get(i), scene, true);
                }
            }
        }
    }

    /** Puts capsules where the game put their entities, also those nobody moves. */
    void follow(PhysicsScene scene) {
        for (int i = 0; i < all.size; i++) {
            follow(all.get(i), scene);
        }
    }

    /** The entity's capsule, made now if the component is new; null without one. */
    Held find(int entity, PhysicsScene scene) {
        CapsuleBody component = world.isAlive(entity) ? world.get(entity, CapsuleBody.class) : null;
        if (component == null || world.get(entity, Transform.class) == null) {
            return null;
        }
        Held held = byEntity.get(entity);
        if (held != null && held.component == component) {
            return held;
        }
        if (held != null) {
            remove(held, scene, true);
        }
        held = new Held(entity, component);
        held.stamp = stamp;
        held.rejected = make(held, scene);
        byEntity.put(entity, held);
        all.add(held);
        if (held.rejected != null) {
            LOG.error(physics.name(entity) + " gets no capsule: " + held.rejected);
        } else {
            physics.capsuleAdded(held);
        }
        return held;
    }

    private String make(Held held, PhysicsScene scene) {
        CapsuleBody c = held.component;
        if (world.has(held.entity, RigidBody.class)) {
            return "it has a RigidBody as well; a character needs the CapsuleBody only";
        }
        Physics.worldScale(world, world.get(held.entity, Transform.class), scale);
        held.radius = c.radius * Math.max(Math.abs(scale.x), Math.abs(scale.z));
        held.height = c.height * Math.abs(scale.y);
        if (!(held.radius > 0f) || !(held.height > 0f) || !Float.isFinite(held.radius)
                || !Float.isFinite(held.height)) {
            return "CapsuleBody.radius is " + c.radius + " and height " + c.height + " with the scale " + scale
                    + "; both must be above 0";
        }
        if (held.height < 2f * held.radius) {
            return "CapsuleBody.height is " + held.height + " and must be at least twice the radius of " + held.radius;
        }
        if (!(c.maxSlope >= 0f && c.maxSlope <= 89f)) {
            return "CapsuleBody.maxSlope is " + c.maxSlope + " and must be 0 to 89 degrees";
        }
        if (!(c.stepHeight >= 0f && c.stepHeight <= held.height / 2f)) {
            return "CapsuleBody.stepHeight is " + c.stepHeight + " and must be 0 to half the height, "
                    + held.height / 2f;
        }
        if (!(c.mass > 0f) || !Float.isFinite(c.mass) || !(c.pushMass >= 0f)) {
            return "CapsuleBody.mass is " + c.mass + " and must be above 0, and pushMass " + c.pushMass
                    + ", 0 or more";
        }
        if (c.layer < 0 || c.layer > 31) {
            return "CapsuleBody.layer is " + c.layer + " and must be 0 to 31";
        }
        world.transforms().getWorldPosition(held.entity, held.position);
        if (!Physics.finite(held.position)) {
            return "its Transform has a number that is not finite";
        }
        String full = physics.noRoom();
        if (full != null) {
            return full;
        }
        held.slope = c.maxSlope;
        held.capsule = scene.addCapsule(held.radius, held.height, c.maxSlope * MathUtils.degreesToRadians, c.mass,
                c.layer, c.mask, held.position.x, held.position.y, held.position.z);
        return held.capsule == null ? scene.error : null;
    }

    /** After a step: tells the water where the characters' feet are. */
    void wade(Waters waters, float delta) {
        for (int i = 0; i < all.size; i++) {
            Held held = all.get(i);
            if (held.capsule != null) {
                float speed = Float.isNaN(held.before.x) ? 0f : held.before.dst(held.position) / delta;
                waters.feet(held.entity, held.position, speed);
                held.before.set(held.position);
            }
        }
        waters.forgetGone();
    }

    void remove(Held held, PhysicsScene scene, boolean wake) {
        if (held.capsule != null) {
            physics.capsuleRemoved(held);
            scene.removeCapsule(held.capsule, wake);
            held.capsule = null;
        }
        byEntity.remove(held.entity);
        all.removeValue(held, true);
    }

    void refresh(int entity, PhysicsScene scene) {
        Held held = byEntity.get(entity);
        if (held != null) {
            remove(held, scene, true);
        }
        find(entity, scene);
    }

    void close(PhysicsScene scene) {
        while (all.size > 0) {
            remove(all.peek(), scene, false);
        }
    }

    /** The body others meet, or null. */
    PhysicsScene.Body inner(int entity) {
        Held held = byEntity.get(entity);
        return held == null || held.capsule == null ? null : held.capsule.inner;
    }

    boolean current(Held held) {
        return world.isAlive(held.entity) && world.get(held.entity, CapsuleBody.class) == held.component
                && world.get(held.entity, Transform.class) != null;
    }

    // ---- one-way bodies -----------------------------------------------------------------------------------------

    void addBoard(PhysicsScene.Body body, PhysicsScene scene) {
        Board board = new Board(body);
        boards.add(board);
        measure(board, scene);
    }

    void removeBoard(PhysicsScene.Body body) {
        for (int i = boards.size - 1; i >= 0; i--) {
            if (boards.get(i).body == body) {
                Board gone = boards.removeIndex(i);
                for (int k = 0; k < all.size; k++) {
                    if (all.get(k).board == gone) {
                        all.get(k).board = null;
                    }
                }
            }
        }
    }

    /** Looks where the one-way bodies are and how fast they rise: once a step, when their velocity is set. */
    void measureBoards(PhysicsScene scene) {
        for (int i = 0; i < boards.size; i++) {
            measure(boards.get(i), scene);
        }
    }

    private static void measure(Board board, PhysicsScene scene) {
        scene.readBounds(board.body);
        board.minX = scene.x;
        board.minZ = scene.z;
        board.maxX = scene.qx;
        board.maxZ = scene.qz;
        board.top = scene.qy;
        if (board.body.movesByItself()) {
            scene.readVelocity(board.body);
            board.rises = scene.y;
        }
    }

    /**
     * Chooses the one-way bodies it goes through in this step: all near it whose top is above its feet, or that it
     * leaves upwards or drops through. {@link SceneCapsules#passAll} ends it.
     */
    private void passBoards(Held held, Vector3 feet, Vector3 velocity, boolean stick, float delta,
            SceneCapsules capsules) {
        for (int i = 0; i < boards.size; i++) {
            Board board = boards.get(i);
            float near = held.radius + 0.5f + (velocity == null ? 0f
                    : delta * Math.max(Math.abs(velocity.x), Math.abs(velocity.z)));
            if (feet.x < board.minX - near || feet.x > board.maxX + near || feet.z < board.minZ - near
                    || feet.z > board.maxZ + near) {
                continue;
            }
            boolean on;
            if (held.drops > 0f && (board == held.dropped || board.top > held.dropTop - DROPS_BELOW)) {
                on = false;
            } else if (stick && held.board == board) {
                on = true;
            } else if (velocity != null && !stick && velocity.y > Math.max(0f, board.rises)) {
                on = false;
            } else {
                on = feet.y >= board.top - SUNK - 1.5f * Math.max(0f, board.rises) * delta;
            }
            if (!on) {
                capsules.pass(board.body);
            }
        }
    }

    private Board board(int index) {
        for (int i = 0; i < boards.size; i++) {
            if (boards.get(i).body.index == index) {
                return boards.get(i);
            }
        }
        return null;
    }

    /** Lets it fall through the one-way body it stands on. */
    boolean drop(Held held) {
        if (held.board == null) {
            return false;
        }
        held.drops = DROPS;
        held.dropTop = held.board.top;
        held.dropped = held.board;
        held.board = null;
        return true;
    }

    // ---- moving -------------------------------------------------------------------------------------------------

    private void follow(Held held, PhysicsScene scene) {
        if (held.capsule == null) {
            return;
        }
        world.transforms().getWorldPosition(held.entity, position);
        if (!Physics.finite(position)) {
            if (!held.warnedNumbers) {
                held.warnedNumbers = true;
                LOG.error(physics.name(held.entity) + " has a Transform with a position that is not finite: " + position
                        + "; its capsule stays where it is (logged once)");
            }
            return;
        }
        if (!position.epsilonEquals(held.position, 1e-5f)) {
            held.position.set(position);
            held.groundIndex = -1;
            held.board = null;
            held.drops = 0f;
            passBoards(held, position, null, false, 0f, scene.capsules);
            scene.capsules.place(held.capsule, position.x, position.y, position.z);
            scene.capsules.passAll();
        }
    }

    void move(Held held, Vector3 velocity, boolean stick, float gravity, float fallLimit, float delta,
            PhysicsScene.Body ignore, CapsuleMove out, PhysicsScene scene) {
        CapsuleBody c = held.component;
        SceneCapsules s = scene.capsules;
        follow(held, scene);
        if (c.maxSlope != held.slope && c.maxSlope >= 0f && c.maxSlope <= 89f) {
            held.slope = c.maxSlope;
            s.maxSlope(held.capsule, c.maxSlope * MathUtils.degreesToRadians);
        }
        out.turned = 0f;
        asked.set(velocity);
        float carriedX = 0f;
        float carriedY = 0f;
        float carriedZ = 0f;
        if (stick) {
            s.readGroundVelocity(held.capsule);
            carriedX = s.groundX * delta;
            carriedY = s.groundY * delta;
            carriedZ = s.groundZ * delta;
            asked.add(s.groundX, s.groundY, s.groundZ);
            out.turned = turned(held, scene, delta);
        }
        float step = c.stepHeight >= 0f ? Math.min(c.stepHeight, held.height / 2f) : 0f;
        float oldX = held.position.x;
        float oldY = held.position.y;
        float oldZ = held.position.z;
        passBoards(held, held.position, velocity, stick, delta, s);
        if (ignore != null) {
            s.pass(ignore);
        }
        held.drops -= delta;
        s.move(held.capsule, velocity.x, velocity.y, velocity.z, stick, step, gravity, delta);
        if (s.y < fallLimit) {
            LOG.debug(physics.name(held.entity) + " fell below PhysicsConfig.fallLimit and was stopped");
            s.place(held.capsule, oldX, oldY, oldZ);
            s.x = oldX;
            s.y = oldY;
            s.z = oldZ;
        }
        s.passAll();
        out.moved.set(s.x - oldX - carriedX, s.y - oldY - carriedY, s.z - oldZ - carriedZ);
        held.position.set(s.x, s.y, s.z);
        Transform t = world.get(held.entity, Transform.class);
        if (t.getParent() == World.NONE) {
            t.position.set(held.position);
        } else {
            world.transforms().setWorldPosition(held.entity, s.x, s.y, s.z);
            world.transforms().getWorldPosition(held.entity, held.position);
        }
        if (stick && s.steep && s.ground >= 0) {
            edge(held, s);
        }
        out.grounded = s.ground >= 0 && !s.steep;
        out.sliding = s.ground >= 0 && s.steep;
        out.ground = physics.entityAt(s.ground);
        held.groundIndex = out.grounded && physics.kinematicAt(s.ground) ? s.ground : -1;
        held.groundEntity = out.ground;
        held.board = out.grounded && boards.size > 0 ? board(s.ground) : null;
        if (s.ground >= 0) {
            out.groundNormal.set(s.normalX, s.normalY, s.normalZ).nor();
        } else {
            out.groundNormal.set(0f, 1f, 0f);
        }
        out.groundVelocity.set(s.groundX, s.groundY, s.groundZ);
        meet(held, out, s);
        push(held, scene, delta);
    }

    /**
     * The round end on the edge of a step touches it like steep ground. If what is behind the edge can be stood on, so
     * can the edge: it takes that ground's normal.
     */
    private void edge(Held held, SceneCapsules s) {
        for (int i = 0; i < s.contacts; i++) {
            if (s.contact(i) != s.ground) {
                continue;
            }
            float nx = s.number(i, 0);
            float nz = s.number(i, 2);
            float flat = (float) Math.sqrt(nx * nx + nz * nz);
            if (s.number(i, 1) < 0.01f || flat < 0.01f) {
                continue;
            }
            other.set(s.number(i, 6) - nx / flat * BEHIND, s.number(i, 7) + BEHIND,
                    s.number(i, 8) - nz / flat * BEHIND);
            if (physics.raycast(other, DOWN, 3f * BEHIND, held.component.mask, held.entity, under)
                    && under.normal.y >= MathUtils.cosDeg(held.slope)) {
                s.steep = false;
                s.normalX = under.normal.x;
                s.normalY = under.normal.y;
                s.normalZ = under.normal.z;
                return;
            }
        }
    }

    /** Degrees around Y that the kinematic body under it turns in the next step. */
    private float turned(Held held, PhysicsScene scene, float delta) {
        if (held.groundIndex < 0 || physics.entityAt(held.groundIndex) != held.groundEntity
                || !physics.kinematicAt(held.groundIndex)) {
            return 0f;
        }
        scene.readSpin(physics.bodyAt(held.groundIndex));
        return scene.y * MathUtils.radiansToDegrees * delta;
    }

    /** Finds the wall, the ceiling and what crushes it among the contacts. */
    private void meet(Held held, CapsuleMove out, SceneCapsules s) {
        out.wall = World.NONE;
        out.wallNormal.setZero();
        out.ceiling = false;
        out.crushedBy = World.NONE;
        float most = Float.MAX_VALUE;
        for (int i = 0; i < s.contacts; i++) {
            float distance = s.number(i, 9);
            int index = s.contact(i);
            if (distance < -CRUSHED * held.radius && out.crushedBy == World.NONE && physics.kinematicAt(index)) {
                physics.pointVelocity(index, s.number(i, 6), s.number(i, 7), s.number(i, 8), other);
                if (other.x * s.number(i, 0) + other.y * s.number(i, 1) + other.z * s.number(i, 2) > LEAST_SPEED) {
                    out.crushedBy = physics.entityAt(index);
                }
            }
            if (!s.touched(i) && distance > TOUCH) {
                continue;
            }
            float ny = s.number(i, 4);
            if (ny < -WALL) {
                out.ceiling |= s.touched(i);
            } else if (ny < WALL) {
                float against = asked.x * s.number(i, 3) + asked.z * s.number(i, 5) + distance;
                if (against < most) {
                    most = against;
                    out.wall = physics.entityAt(index);
                    out.wallNormal.set(s.number(i, 3), ny, s.number(i, 5));
                }
            }
        }
    }

    /**
     * Gives the dynamic bodies in its way the speed it wanted to go, as far as its strength allows: at the height of
     * their centre, so they slide and do not tip over.
     */
    private void push(Held held, PhysicsScene scene, float delta) {
        SceneCapsules s = scene.capsules;
        float most = held.component.pushMass;
        if (!(most > 0f)) {
            return;
        }
        for (int i = 0; i < s.contacts; i++) {
            int index = s.contact(i);
            PhysicsScene.Body body = physics.bodyAt(index);
            if (body == null || !(body.mass > 0f) || body.mass > most || !s.touched(i) && s.number(i, 9) > TOUCH
                    || pushed(s, index, i)) {
                continue;
            }
            float nx = -s.number(i, 0);
            float nz = -s.number(i, 2);
            float flat = (float) Math.sqrt(nx * nx + nz * nz);
            if (flat < WALL) {
                continue;   // it stands on it, or it is above
            }
            nx /= flat;
            nz /= flat;
            scene.readVelocity(body);
            float wanted = asked.x * nx + asked.z * nz;
            float has = scene.x * nx + scene.z * nz;
            float more = wanted - has;
            if (wanted <= LEAST_SPEED || more <= LEAST_SPEED || has < COMES) {
                continue;
            }
            float impulse = Math.min(more * body.mass, most * PUSH * delta);
            scene.readCentre(body);
            scene.addImpulse(body, nx * impulse, 0f, nz * impulse, s.number(i, 6), scene.y, s.number(i, 8));
        }
    }

    private static boolean pushed(SceneCapsules s, int index, int before) {
        for (int i = 0; i < before; i++) {
            if (s.contact(i) == index) {
                return true;
            }
        }
        return false;
    }

    /** Whether nothing is where the capsule would stand. */
    /** False, and nothing changes, if a taller one has no room. */
    boolean setHeight(Held held, float height, PhysicsScene scene) {
        if (!(height >= 2f * held.radius)) {
            throw new IllegalArgumentException("A capsule of radius " + held.radius + " m cannot be " + height
                    + " m high: at least twice the radius");
        }
        if (height == held.height) {
            return true;
        }
        if (height > held.height) {
            world.transforms().getWorldPosition(held.entity, stands);
            if (!fits(held, stands, height)) {
                return false;
            }
        }
        held.component.height *= height / held.height;   // the entity's scale stays
        refresh(held.entity, scene);
        return true;
    }

    boolean fits(Held held, Vector3 feet) {
        return fits(held, feet, held.height);
    }

    private boolean fits(Held held, Vector3 feet, float height) {
        float gap = Math.min(0.02f, 0.1f * held.radius);
        position.set(feet.x, feet.y + height / 2f, feet.z);
        physics.overlapCapsule(position, held.radius - gap, height - 2f * gap, null, held.component.mask, found);
        for (int i = 0; i < found.size; i++) {
            if (found.get(i) != held.entity && !physics.passes(found.get(i), feet.y + SUNK)) {
                return false;
            }
        }
        return true;
    }
}
