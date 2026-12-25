package dev.ember3d.kit.cover;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.character.AimBody;
import dev.ember3d.kit.character.CharacterBackend;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.HitParts;
import java.util.Objects;

/**
 * Moves characters with a {@link CoverMover} into, along and out of cover (F3-162), in the fixed step: add it before the
 * {@code CharacterControllerSystem}, whose walking it replaces meanwhile. It keeps them down behind low cover through
 * their {@link Crouch}, leans their {@link AimBody}, and says over which shoulder their {@link ShoulderCamera} looks.
 */
@PublicApi
public final class CoverMoverSystem extends EntitySystem {

    private static final float ARRIVED = 0.03f;
    /** Longer it does not try to get to a cover, in seconds. */
    private static final float ENTERS = 1.5f;
    private static final float RUNS = 5f;
    /** Without cover behind it for so long it is free. */
    private static final float BROKEN = 0.1f;
    /** An open end that is farther away is not leaned out at. */
    private static final float NEAR_END = 1.6f;
    private static final float TURN = 600f;
    private static final float PUSHES = 0.7f;
    /** How fast it gets its speed along an edge, per second. */
    private static final float EASE = 12f;

    private final CoverEdges edges;
    private final CharacterBackend backend;
    private final CharacterHit hit = new CharacterHit();
    private final Family rigs;
    private final Vector3 at = new Vector3();
    private final Vector3 goal = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();

    public CoverMoverSystem(World world, CoverEdges edges, CharacterBackend backend) {
        super(Phase.FIXED, world.family(CoverMover.class, CharacterController.class, Transform.class));
        this.edges = Objects.requireNonNull(edges, "edges");
        this.backend = Objects.requireNonNull(backend, "backend");
        rigs = world.family(ShoulderCamera.class);
    }

    @Override
    protected void process(int entity, float delta) {
        CoverMover m = world().get(entity, CoverMover.class);
        CharacterController c = world().get(entity, CharacterController.class);
        at.set(world().get(entity, Transform.class).position);
        m.time += delta;
        if (m.asksLeave && m.state != CoverMover.State.VAULTING) {
            free(entity, m);
        }
        switch (m.state) {
            case NONE -> look(m);
            case ENTERING -> enter(entity, m, c, delta);
            case RUNNING -> run(entity, m, c, delta);
            case VAULTING -> vault(entity, m, c, delta);
            default -> covered(entity, m, c, delta);
        }
        m.asksEnter = false;
        m.asksLeave = false;
        m.asksRun = false;
        m.asksVault = false;
    }

    private void look(CoverMover m) {
        if (m.asksEnter) {
            CoverEdge e = edges.lookedAt(at, m.look, m.reach);
            if (e != null) {
                begin(m, e, CoverMover.State.ENTERING);
                m.tookNow = true;
                return;
            }
        }
        if (m.asksRun) {
            runTo(m, null);
        }
    }

    private void begin(CoverMover m, CoverEdge e, CoverMover.State state) {
        m.state = state;
        m.edge = e;
        m.place = e.nearest(at);
        e.at(m.place, m.to);
        m.turning = false;
        m.time = 0f;
        m.out = 0f;
        m.moves = 0f;
        m.pushes = 0f;
        m.corners = 0f;
        m.misses = 0f;
        m.along = 0f;
        m.away = 0f;
        m.side = sideOf(m, e, m.place);
    }

    /** The end to use first: an open one, the nearer of two, and for low cover the one that the view goes to. */
    private int sideOf(CoverMover m, CoverEdge e, float place) {
        if (e.openFrom != e.openTo) {
            return e.openTo ? 1 : -1;
        }
        if (e.kind == CoverKind.HIGH) {
            return place > e.length() / 2f ? 1 : -1;
        }
        e.along(right);
        return m.look.x * right.x + m.look.z * right.z < 0f ? -1 : 1;
    }

    private boolean runTo(CoverMover m, CoverEdge not) {
        CoverEdge e = edges.lookedAt(at, m.look, m.runReach, 0.94f, not);
        if (e == null) {
            return false;
        }
        e.at(e.nearest(at), to);
        if (!edges.freeWay(at, to)) {   // straight to where it looks, then
            return false;
        }
        begin(m, e, CoverMover.State.RUNNING);
        return true;
    }

    private void enter(int entity, CoverMover m, CharacterController c, float delta) {
        if (m.time > ENTERS || m.edge.gone) {
            free(entity, m);
            return;
        }
        if (m.turning) {
            if (go(c, m.turn, m.enterSpeed * 0.6f, Float.NaN, delta) < 0.12f) {
                m.turning = false;
            }
            return;
        }
        if (go(c, m.to, m.enterSpeed * (m.time > 0f && m.edge.kind == CoverKind.LOW ? 0.8f : 1f), Float.NaN, delta)
                < ARRIVED) {
            m.state = CoverMover.State.IN;
            m.time = 0f;
        }
        down(entity, m.edge.kind == CoverKind.LOW && at.dst2(m.to) < 1f);
        camera(entity, m);
    }

    private void run(int entity, CoverMover m, CharacterController c, float delta) {
        if (m.time > RUNS || m.edge.gone) {
            free(entity, m);
            return;
        }
        down(entity, false);
        if (go(c, m.to, m.runSpeed, Float.NaN, delta) < 0.9f) {
            m.state = CoverMover.State.ENTERING;
            m.time = 0f;
        }
    }

    private void covered(int entity, CoverMover m, CharacterController c, float delta) {
        CoverEdge e = m.edge;
        e.at(m.place, goal).y = at.y;
        m.misses = !e.gone && edges.stands(e, goal) ? 0f : m.misses + delta;
        if (m.misses > BROKEN || e.gone) {
            edges.remove(e);
            free(entity, m);
            return;
        }
        if (m.asksRun && runTo(m, e)) {
            clearLooks(entity);
            return;
        }
        if (m.asksVault && e.kind == CoverKind.LOW && beginVault(entity, m)) {
            return;
        }
        boolean low = e.kind == CoverKind.LOW;
        float whole = e.length();
        float push = Math.abs(m.along) < 0.25f ? 0f : MathUtils.clamp(m.along, -1f, 1f);
        if (m.state == CoverMover.State.IN && !m.aiming) {
            m.pushes = m.away > PUSHES && Math.abs(m.along) < 0.6f ? m.pushes + delta : 0f;
            if (m.pushes >= m.leaveAfter) {
                free(entity, m);
                return;
            }
            boolean ends = push > 0f && m.place >= whole - 1e-3f || push < 0f && m.place <= 1e-3f;
            m.corners = ends ? m.corners + delta : 0f;
            if (m.corners >= m.cornerAfter && corner(m, push > 0f)) {
                return;
            }
            if (push != 0f && (low || (push > 0f ? e.openTo : e.openFrom) || !(e.openTo || e.openFrom))) {
                m.side = push > 0f ? 1 : -1;
            }
        }
        boolean out = m.aiming && canLean(m, e, whole);
        if (out && m.state == CoverMover.State.IN) {
            m.state = CoverMover.State.LEANING;
            m.over = low ? 0 : m.side;
        }
        m.out = MathUtils.clamp(m.out + (out ? 1f : -1f) * delta / Math.max(0.02f, m.leanSeconds), 0f, 1f);
        float speed = m.speed * push;
        if (m.state == CoverMover.State.LEANING) {
            if (m.out == 0f) {
                m.state = CoverMover.State.IN;
            }
            speed *= low ? 0.5f : 0f;
            if (!low && out) {   // to the end first
                float end = m.over > 0 ? whole : 0f;
                float most = m.enterSpeed * delta;
                m.place += MathUtils.clamp(end - m.place, -most, most);
            }
        }
        m.moves += (speed - m.moves) * (1f - (float) Math.exp(-EASE * delta));
        m.place = MathUtils.clamp(m.place + m.moves * delta, 0f, whole);
        e.at(m.place, goal);
        e.along(right);
        if (!low && m.state == CoverMover.State.LEANING) {
            goal.mulAdd(right, m.over * m.leanOut * m.out);
        }
        boolean aims = m.state == CoverMover.State.LEANING || m.blind;
        float face = aims ? MathUtils.atan2(m.look.x, m.look.z) * MathUtils.radiansToDegrees
                : MathUtils.atan2(right.x * m.side, right.z * m.side) * MathUtils.radiansToDegrees;
        go(c, goal, m.enterSpeed, face, delta);
        down(entity, low && m.out < 0.35f);
        AimBody body = world().get(entity, AimBody.class);
        if (body != null) {
            body.lean = low ? 0f : m.over * m.leanDegrees * m.out;
        }
        HitParts parts = world().get(entity, HitParts.class);
        if (parts != null) {
            parts.coveredBelow = !low && m.state == CoverMover.State.LEANING ? m.coveredBelow : 0f;
        }
        camera(entity, m);
    }

    /** Low cover is risen above anywhere; at high cover an open end has to be near. */
    private boolean canLean(CoverMover m, CoverEdge e, float whole) {
        if (e.kind == CoverKind.LOW) {
            return true;
        }
        if (m.state == CoverMover.State.LEANING) {
            return true;
        }
        boolean toRight = e.openTo && whole - m.place < NEAR_END;
        boolean toLeft = e.openFrom && m.place < NEAR_END;
        if (!toRight && !toLeft) {
            return false;
        }
        if (toRight != toLeft) {
            m.side = toRight ? 1 : -1;
        }
        return true;
    }

    private boolean corner(CoverMover m, boolean toRight) {
        CoverEdge e = m.edge;
        CoverEdge next = e.next(toRight);
        if (next == null) {
            return false;
        }
        Vector3 end = toRight ? e.to : e.from;
        e.along(right).scl(toRight ? 1f : -1f);
        boolean outer = next.normal.dot(right) > 0.3f;
        boolean far = next.to.dst2(end) < next.from.dst2(end);
        m.edge = next;
        m.place = far ? next.length() : 0f;
        next.at(m.place, m.to);
        m.turning = outer;
        if (outer) {
            m.turn.set(CoverEdges.turn(e, next, end, m.to));
        }
        // going on the same way round: left stays left
        m.side = far ? -1 : 1;
        m.state = CoverMover.State.ENTERING;
        m.time = 0f;
        m.corners = 0f;
        m.moves = 0f;
        return true;
    }

    /** Finds room behind the cover, not too deep, and how high it is. */
    private boolean beginVault(int entity, CoverMover m) {
        Vector3 n = m.edge.normal;
        float radius = backend.radius(entity);
        int mask = backend.mask(entity);
        float top = at.y;
        for (float d = edges.gap + 0.05f; d < edges.gap + m.vaultDepth + 2f * radius + 0.2f; d += 0.1f) {
            from.set(at.x - n.x * d, at.y + 1.6f, at.z - n.z * d);
            to.set(from.x, at.y - 0.7f, from.z);
            if (!backend.cast(entity, from, to, 0f, mask, hit)) {
                return false;   // an abyss
            }
            if (hit.point.y < at.y + 0.3f && d > edges.gap + radius) {
                m.to.set(from.x, hit.point.y + 0.02f, from.z);
                if (backend.fits(entity, m.to)) {
                    m.way.set(at);
                    m.top = top + 0.06f;
                    m.state = CoverMover.State.VAULTING;
                    m.time = 0f;
                    clearLooks(entity);
                    down(entity, true);   // a small ball gets over more easily
                    return true;
                }
            }
            top = Math.max(top, hit.point.y);
        }
        return false;
    }

    private void vault(int entity, CoverMover m, CharacterController c, float delta) {
        float u = Math.min(1f, m.time / Math.max(0.1f, m.vaultSeconds));
        float over = MathUtils.clamp((u - 0.28f) / 0.5f, 0f, 1f);
        float up = MathUtils.clamp(u / 0.3f, 0f, 1f);
        float fall = MathUtils.clamp((u - 0.75f) / 0.25f, 0f, 1f);
        goal.set(m.way).lerp(m.to, over);
        goal.y = MathUtils.lerp(MathUtils.lerp(m.way.y, m.top, up), m.to.y, fall * fall);
        float yaw = MathUtils.atan2(-m.edge.normal.x, -m.edge.normal.z) * MathUtils.radiansToDegrees;
        move(c, goal.x - at.x, goal.y - at.y, goal.z - at.z, yaw, delta);
        if (u >= 1f) {
            free(entity, m);
        }
    }

    /** Leaves whatever it does: it walks by itself again. */
    private void free(int entity, CoverMover m) {
        m.state = CoverMover.State.NONE;
        m.out = 0f;
        m.time = 0f;
        m.tookNow = false;
        clearLooks(entity);
        down(entity, false);
    }

    private void clearLooks(int entity) {
        AimBody body = world().get(entity, AimBody.class);
        if (body != null) {
            body.lean = 0f;
        }
        HitParts parts = world().get(entity, HitParts.class);
        if (parts != null) {
            parts.coveredBelow = 0f;
        }
    }

    private void down(int entity, boolean down) {
        Crouch crouch = world().get(entity, Crouch.class);
        if (crouch != null) {
            crouch.keepDown = down;
        }
    }

    private void camera(int entity, CoverMover m) {
        for (int i = 0; i < rigs.entities().size; i++) {
            ShoulderCamera rig = world().get(rigs.entities().get(i), ShoulderCamera.class);
            if (rig != null && rig.target != null && rig.target.entity(world()) == entity) {
                rig.side = m.side;
            }
        }
    }

    /** Goes over the ground to a place and turns; NaN faces the way. Returns how far it was. */
    private float go(CharacterController c, Vector3 place, float speed, float yaw, float delta) {
        float dx = place.x - at.x;
        float dz = place.z - at.z;
        float away = (float) Math.sqrt(dx * dx + dz * dz);
        float part = away < 1e-5f ? 0f : Math.min(1f, speed * delta / away);
        float face = !Float.isNaN(yaw) ? yaw
                : away < 0.05f ? c.yaw : MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees;
        move(c, dx * part, 0f, dz * part, face, delta);
        return away * (1f - part);
    }

    private static void move(CharacterController c, float x, float y, float z, float yaw, float delta) {
        float turn = (yaw - c.yaw) % 360f;
        turn = turn > 180f ? turn - 360f : turn < -180f ? turn + 360f : turn;
        turn = MathUtils.clamp(turn, -TURN * delta, TURN * delta);
        float sin = MathUtils.sinDeg(c.yaw + turn);
        float cos = MathUtils.cosDeg(c.yaw + turn);
        c.takeMotion(cos * x - sin * z, y, sin * x + cos * z, turn);
    }
}
