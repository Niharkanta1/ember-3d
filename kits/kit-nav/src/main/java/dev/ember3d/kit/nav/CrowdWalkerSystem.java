package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.CrowdLinkReached;
import dev.ember3d.nav.NavCrowd;
import java.util.Objects;

/**
 * Walkers in a crowd (F3-100): entities with a {@link Walker} and a {@link CrowdAgent} in {@code DESIRED_VELOCITY} mode.
 * The crowd finds their ways and keeps them off each other, its wanted velocity becomes their {@code Intent}, and the
 * character system moves them. Over links the {@code WalkerSystem} takes them, with the character's own jump. Writes
 * the agent's top speed, arrival distance and filter from the character and the walker.
 *
 * <p>{@link NavKitBridge#addSystems} adds it where it belongs: after the {@code CrowdSystem}.
 */
@PublicApi
public final class CrowdWalkerSystem extends EntitySystem {

    private static final WayKind[] WAYS = WayKind.values();
    /** A target that moved less than this is not told anew, metres. */
    private static final float MOVED = 0.1f;
    /** Seconds before a target off the mesh is tried again. */
    private static final float AGAIN = 0.5f;
    /** A target above or below by more is on another floor, metres. */
    private static final float SAME_FLOOR = 1.5f;

    /** What the crowd was told about a walker. */
    private static final class Told {
        final Vector3 target = new Vector3();
        /** The crowd takes the target; else it is tried again. */
        boolean sent;
        boolean linked;
        float again;
        /** The mesh's when it was sent: a target may have got ground of its own since. */
        int version;
    }

    private final NavMeshBackend backend;
    private final NavCrowd crowd;
    private final IntMap<Told> told = new IntMap<>();

    /** @param backend one with a crowd */
    public CrowdWalkerSystem(World world, NavMeshBackend backend, EventBus events) {
        super(Phase.FIXED, world.family(Walker.class, CrowdAgent.class, Transform.class));
        this.backend = Objects.requireNonNull(backend, "backend");
        crowd = Objects.requireNonNull(backend.crowd(), "the backend has no crowd");
        events.on(CrowdLinkReached.class, this::linkReached);
    }

    private void linkReached(CrowdLinkReached e) {
        if (!world().isAlive(e.entity()) || !world().has(e.entity(), CrowdAgent.class)) {
            return;
        }
        Walker w = world().get(e.entity(), Walker.class);
        Told t = told.get(e.entity());
        if (w != null && w.active && t != null) {
            t.linked = true;
            w.takeLink(WAYS[e.kind().ordinal() + 1], e.userId(), e.start(), e.end());
        } else if (w != null) {   // stopped meanwhile: it is where its character is
            crowd.finishLink(e.entity());
        }
    }

    @Override
    protected void process(int entity, float delta) {
        Walker w = world().get(entity, Walker.class);
        CrowdAgent agent = world().get(entity, CrowdAgent.class);
        if (agent.mode != CrowdAgent.Mode.DESIRED_VELOCITY) {
            throw new IllegalStateException("Entity " + entity + " \"" + world().name(entity) + "\" has a Walker and a "
                    + "CrowdAgent in " + agent.mode + " mode, so two would move it; set mode DESIRED_VELOCITY");
        }
        Told t = told.get(entity);
        if (t != null && t.linked && !w.onLink()) {
            crowd.finishLink(entity);
            t.linked = false;
        }
        boolean busy = w.active && !w.onLink() && world().has(entity, Busy.class);
        if (!w.active || busy) {
            if (t != null) {
                crowd.stop(entity);
                told.remove(entity);
            }
            if (busy) {
                Intent in = world().get(entity, Intent.class);
                in.moveX = 0f;
                in.moveZ = 0f;
            }
            return;
        }
        float top = topSpeed(entity, agent.maxSpeed);
        agent.maxSpeed = Math.max(0.01f, top * w.speed);
        agent.arrivalDistance = w.arrivalDistance;
        agent.filter = backend.known(w.kind);
        if (t == null) {   // once each time it is sent off
            t = new Told();
            told.put(entity, t);
        }
        if (w.onLink()) {
            return;   // the WalkerSystem has written its Intent
        }
        float height = world().get(entity, Transform.class).position.y;
        send(entity, w, t, height, delta);
        Intent in = world().get(entity, Intent.class);
        Vector3 v = agent.desiredVelocity;
        float scale = t.sent ? 1f / Math.max(top, (float) Math.sqrt(v.x * v.x + v.z * v.z)) : 0f;
        in.moveX = v.x * scale;
        in.moveZ = v.z * scale;
        in.faceX = 0f;
        in.faceZ = 0f;
        in.jumpHeld = false;
        if (w.state == Walker.State.ARRIVED && w.targetEntity != World.NONE) {
            Vector3 p = world().get(entity, Transform.class).position;
            float x = w.target.x - p.x;
            float z = w.target.z - p.z;
            float away = (float) Math.sqrt(x * x + z * z);
            in.faceX = away > 1e-3f ? x / away : 0f;
            in.faceZ = away > 1e-3f ? z / away : 0f;
        }
    }

    private void send(int entity, Walker w, Told t, float height, float delta) {
        t.again -= delta;
        if (t.sent ? t.target.dst2(w.target) > MOVED * MOVED || t.version != backend.version() : t.again <= 0f) {
            boolean was = t.sent;
            t.sent = crowd.setTarget(entity, w.target);
            t.target.set(w.target);
            t.again = AGAIN;
            t.version = backend.version();
            if (was && !t.sent) {
                crowd.stop(entity);
            }
        }
        w.state = !t.sent ? Walker.State.NO_WAY : switch (crowd.state(entity)) {
            // The crowd goes to the mesh nearest to the target: under a bridge that is up, say.
            case ARRIVED -> Math.abs(w.target.y - height) < SAME_FLOOR ? Walker.State.ARRIVED : Walker.State.NO_WAY;
            case NO_WAY -> Walker.State.NO_WAY;
            default -> Walker.State.WALKING;
        };
    }

    /** Metres a second at full {@code Intent}. */
    private float topSpeed(int entity, float otherwise) {
        CharacterController c = world().get(entity, CharacterController.class);
        CharacterMotor m = c == null ? world().get(entity, CharacterMotor.class) : null;
        return Math.max(0.01f, c != null ? c.speed : m != null ? m.speed : otherwise);
    }

    @Override
    protected void end() {
        IntMap.Keys keys = told.keys();
        while (keys.hasNext) {
            int entity = keys.next();
            if (!world().isAlive(entity) || !world().has(entity, Walker.class)
                    || !world().has(entity, CrowdAgent.class)) {
                keys.remove();
            }
        }
    }
}
