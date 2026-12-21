package dev.ember3d.nav;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.event.EventBus;
import dev.ember3d.nav.internal.MeshCrowd;
import dev.ember3d.nav.internal.Walker;

/** One entity in a {@link NavCrowd}: its walker, and what is between that and the entity. */
final class CrowdMember {

    private enum Link { NONE, TO_START, CROSSING, WAITING }

    private static final NavLinkKind[] KINDS = NavLinkKind.values();
    /** Metres a second up or down a ladder. */
    private static final float LADDER_SPEED = 1f;
    /** Seconds to walk up to a link's start, about a metre, before it is taken anyway. */
    private static final float TO_START_SECONDS = 1.5f;
    private static final float AT_START = 0.15f;
    /** What is steered by velocity may go this much faster than its link, to catch up. */
    private static final float CATCH_UP = 2f;
    /** The most that overlapping agents are pushed apart, as a share of their top speed. */
    private static final float PUSH = 0.3f;

    final int entity;
    final CrowdAgent agent;
    final Transform transform;
    final Walker walker;
    /** Seconds until it is looked for on the mesh again. */
    float retry;
    boolean toldOff;
    /** It has been on the mesh, and stands where that was taken away if it is off now. */
    boolean wasPlaced;
    /** How it really moved in the last step. */
    final Vector3 velocity = new Vector3();
    private boolean toldNoWay;
    /** Where the entity was after the last step. */
    private final Vector3 left = new Vector3();
    /** The crowd has to be told where the entity is, moved or not. */
    private boolean unsure;
    private Link link = Link.NONE;
    private float time;
    private float duration;
    /** Where it took the link. */
    private final Vector3 from = new Vector3();
    /** Where it is to be after this step. */
    private final Vector3 at = new Vector3();
    private final Vector3 tmp = new Vector3();

    CrowdMember(int entity, CrowdAgent agent, Transform transform, Walker walker) {
        this.entity = entity;
        this.agent = agent;
        this.transform = transform;
        this.walker = walker;
    }

    private boolean moves() {
        return agent.mode == CrowdAgent.Mode.MOVE_ENTITY;
    }

    CrowdState state() {
        if (link != Link.NONE) {
            return CrowdState.ON_LINK;
        }
        if (!walker.placed() || walker.noWay) {
            return CrowdState.NO_WAY;
        }
        return walker.there() ? CrowdState.ARRIVED : walker.moving() ? CrowdState.MOVING : CrowdState.IDLE;
    }

    /** It was put on the mesh. */
    void placed() {
        link = Link.NONE;
        toldOff = false;
        wasPlaced = true;
        velocity.setZero();
        if (moves()) {
            transform.teleport(walker.x, walker.y, walker.z);
        }
        left.set(transform.position);
    }

    /** Before the crowd's step: what happened to the entity since the last one. */
    void readBack(MeshCrowd crowd, float delta) {
        Vector3 p = transform.position;
        if (!moves() || link == Link.WAITING) {   // something else moves it
            velocity.set(p).sub(left).scl(1f / delta);
        }
        if (link == Link.NONE && (unsure || !p.epsilonEquals(left, 1e-4f))) {
            crowd.follow(walker, p.x, p.y, p.z);
            unsure = false;
        }
        left.set(p);
    }

    /** After the crowd's step: moves the entity or says how it should. */
    void write(CrowdSystem system, MeshCrowd crowd, EventBus events, float delta) {
        if (walker.onLink()) {
            if (link == Link.NONE) {
                link = Link.TO_START;
                time = 0f;
            }
            cross(system, crowd, events, delta);
        } else {
            agent.desiredVelocity.set(walker.velocityX, 0f, walker.velocityZ);
            at.set(walker.x, walker.y, walker.z);
            if (!moves()) {
                pushApart(delta);
            }
            put(delta);
            if (crowd.arrive(walker, agent.arrivalDistance) && !walker.noWay && events != null) {
                events.queue(new CrowdArrived(entity));
            }
        }
        tell(events);
    }

    /**
     * The crowd moves agents that overlap apart, beside their velocities; without that push two of them stand in each
     * other for seconds. Something else moves this one, so the push goes into its wanted velocity (F3-100).
     */
    private void pushApart(float delta) {
        Vector3 v = agent.desiredVelocity;
        float x = (at.x - left.x) / delta - v.x;
        float z = (at.z - left.z) / delta - v.z;
        float push = (float) Math.sqrt(x * x + z * z);
        float most = PUSH * agent.maxSpeed;
        float part = push > most ? most / push : 1f;
        v.x += x * part;
        v.z += z * part;
    }

    /** Not on the mesh: it stands where it is. */
    void standOff(EventBus events) {
        link = Link.NONE;
        agent.desiredVelocity.setZero();
        velocity.setZero();
        tell(events);
    }

    private void tell(EventBus events) {
        CrowdState state = state();
        if (state == CrowdState.NO_WAY && walker.sent()) {
            if (!toldNoWay && events != null) {
                events.queue(new CrowdNoWay(entity));
            }
            toldNoWay = true;
        } else if (state != CrowdState.ON_LINK) {
            toldNoWay = false;
        }
    }

    /** Moves the entity to {@link #at}, unless something else moves it. */
    private void put(float delta) {
        if (!moves()) {
            return;
        }
        velocity.set(at).sub(left).scl(1f / delta);
        transform.position.set(at);
        left.set(at);
        turn(agent.desiredVelocity.x, agent.desiredVelocity.z, delta);
    }

    private void turn(float x, float z, float delta) {
        if (x * x + z * z < 0.01f) {   // too slow to tell where to
            return;
        }
        transform.getForward(tmp);
        float now = MathUtils.atan2(tmp.x, tmp.z) * MathUtils.radiansToDegrees;
        float to = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees;
        float turn = ((to - now) % 360f + 540f) % 360f - 180f;
        float most = agent.turnRate * delta;
        transform.setRotation(now + MathUtils.clamp(turn, -most, most), 0f, 0f);
    }

    // ---- Links ---------------------------------------------------------------------------------------------

    private void cross(CrowdSystem system, MeshCrowd crowd, EventBus events, float delta) {
        time += delta;
        switch (link) {
            case TO_START -> toStart(system, crowd, events, delta);
            case CROSSING -> {
                float part = duration > 0f ? Math.min(1f, time / duration) : 1f;
                along(KINDS[walker.linkKind], part);
                go(crowd, delta, duration > 0f ? CATCH_UP * length() / duration : agent.maxSpeed);
                if (part >= 1f) {
                    finish(crowd);
                }
            }
            default -> {   // the game moves it
                agent.desiredVelocity.setZero();
                Vector3 p = transform.position;
                crowd.carry(walker, p.x, p.y, p.z);
            }
        }
    }

    /** The crowd lets go about a metre before the link; the rest is walked straight. */
    private void toStart(CrowdSystem system, MeshCrowd crowd, EventBus events, float delta) {
        float[] start = walker.linkStart;
        Vector3 p = transform.position;
        float x = start[0] - p.x;
        float z = start[2] - p.z;
        float away = (float) Math.sqrt(x * x + z * z);
        float step = agent.maxSpeed * delta;
        if (away > (moves() ? step : AT_START) && time < TO_START_SECONDS) {
            float part = Math.min(1f, step / away);
            at.set(p.x + x * part, p.y + (start[1] - p.y) * part, p.z + z * part);
            go(crowd, delta, agent.maxSpeed);
            return;
        }
        at.set(start[0], start[1], start[2]);
        go(crowd, delta, agent.maxSpeed);
        NavLinkKind kind = KINDS[walker.linkKind];
        if (events != null) {
            float[] end = walker.linkEnd;
            events.queue(new CrowdLinkReached(entity, kind, walker.linkUserId,
                    new Vector3(start[0], start[1], start[2]), new Vector3(end[0], end[1], end[2])));
        }
        from.set(transform.position);
        time = 0f;
        duration = seconds(system, kind);
        link = system.handleLinks ? Link.CROSSING : Link.WAITING;
    }

    /** Where a link of a kind takes it in a part of its time, into {@link #at}. */
    private void along(NavLinkKind kind, float part) {
        float[] end = walker.linkEnd;
        at.set(from).lerp(tmp.set(end[0], end[1], end[2]), part);
        if (kind == NavLinkKind.JUMP) {
            // Half the height between the ends on top, so that a jump down goes up first as well.
            float over = 0.3f + 0.15f * (float) Math.hypot(end[0] - from.x, end[2] - from.z)
                    + 0.5f * Math.abs(end[1] - from.y);
            at.y += over * 4f * part * (1f - part);
        } else if (kind == NavLinkKind.DROP) {   // out over the edge first, then down
            at.y = from.y + (end[1] - from.y) * part * part;
        }
    }

    private float length() {
        return from.dst(walker.linkEnd[0], walker.linkEnd[1], walker.linkEnd[2]);
    }

    private float seconds(CrowdSystem system, NavLinkKind kind) {
        float set = system.linkTime(kind);
        return set >= 0f ? set
                : length() / (kind == NavLinkKind.LADDER ? LADDER_SPEED : Math.max(0.1f, agent.maxSpeed));
    }

    /** Moves the entity to {@link #at}, or asks for the velocity that takes it there. */
    private void go(MeshCrowd crowd, float delta, float fastest) {
        agent.desiredVelocity.set(at).sub(transform.position).scl(1f / delta).limit(fastest);
        put(delta);
        Vector3 p = transform.position;
        crowd.carry(walker, p.x, p.y, p.z);
    }

    /** Puts it down at the end of its link, if it is on one. */
    void finish(MeshCrowd crowd) {
        if (link == Link.NONE) {
            return;
        }
        crowd.leaveLink(walker);
        link = Link.NONE;
        if (moves()) {
            transform.position.set(walker.x, walker.y, walker.z);
            left.set(transform.position);
        } else {
            unsure = true;
        }
    }
}
