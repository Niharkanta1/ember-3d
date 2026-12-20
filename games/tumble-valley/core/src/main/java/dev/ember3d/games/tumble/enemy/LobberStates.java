package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.navgrid.LinkKind;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavPath;
import dev.ember3d.navgrid.PathFinder;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.data.PrefabLibrary;
import java.util.Map;

/**
 * The Lobber's states (F3-092): {@code climb} goes along a path over heights (F3-086) to the place {@link LobberAim}
 * picks, jumping up edges where the path says; {@code lob} stands, faces the player and throws a bomb every
 * {@code lob.every} seconds onto where the player stands, in {@code lob.flight} seconds; it climbs again when the
 * player has gone out of reach or below it no longer, every {@code lob.repick} seconds at the most.
 */
public final class LobberStates {

    static final String CLIMB = "climb";
    static final String LOB = "lob";
    /** A point of the path is reached this near, metres. */
    private static final float NEAR = 0.6f;
    /** The longest climb before it throws from where it is, seconds. */
    private static final float MOST_CLIMB = 8f;
    /** How high above its feet the bomb leaves its hand, as a share of its height. */
    private static final float HAND = 0.75f;
    /** How far in front of it, metres. */
    private static final float AHEAD = 0.7f;
    /** Gravity, which the bombs fall by (PhysicsConfig's). */
    static final float GRAVITY = 9.81f;

    private final EnemyData data;
    private final PrefabLibrary prefabs;
    private final NavAgent agent = new NavAgent();
    private final PathFinder paths;
    private final LobberAim aim;
    private final IntMap<NavPath> pathOf = new IntMap<>();
    private final Vector2 picked = new Vector2();
    private final Vector3 at = new Vector3();
    private final Vector3 target = new Vector3();
    private final Vector3 throwVelocity = new Vector3();
    /** The bomb's speed, given at its spawn; the map and the vector are reused. */
    private final Map<String, Object> throwOverrides = Map.of("RigidBody.startVelocity", throwVelocity);

    public LobberStates(EnemyData data, PrefabLibrary prefabs, NavGrid grid) {
        this.data = data;
        this.prefabs = prefabs;
        agent.jumpHeight = 1.05f;
        paths = new PathFinder(grid);
        aim = new LobberAim(grid);
    }

    public void register(BrainSystem brains) {
        brains.state(CLIMB, new AiState() {
            @Override
            public void enter(int e, World w) {
                plan(e, w);
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                if (!s.aware) {
                    return EnemyBrains.IDLE;
                }
                w.get(e, Enemy.class).cooldown -= dt;
                return follow(e, w) || w.get(e, Brain.class).stateTime > MOST_CLIMB ? LOB : null;
            }

            @Override
            public void exit(int e, World w) {
                EnemyBrains.stop(w, e);
            }
        });
        brains.state(LOB, new AiState() {
            @Override
            public void enter(int e, World w) {
                EnemyBrains.stop(w, e);
                Enemy en = w.get(e, Enemy.class);
                en.repickLeft = data.kind(en.kind).lob().repick();
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                if (!s.aware || s.target == World.NONE || !w.isAlive(s.target)) {
                    return EnemyBrains.IDLE;
                }
                Enemy en = w.get(e, Enemy.class);
                EnemyKind.Lob lob = data.kind(en.kind).lob();
                EnemyBrains.stop(w, e);
                w.transforms().getWorldPosition(e, at);
                w.transforms().getWorldPosition(s.target, target);
                Intent in = w.get(e, Intent.class);
                in.faceX = target.x - at.x;
                in.faceZ = target.z - at.z;
                float d2 = in.faceX * in.faceX + in.faceZ * in.faceZ;
                en.cooldown -= dt;
                if (en.cooldown <= 0f && d2 <= lob.range() * lob.range()) {
                    throwBomb(w, e, lob);
                    en.cooldown = lob.every();
                }
                en.repickLeft -= dt;
                boolean below = target.y + lob.prefersHeight() * 0.5f <= at.y;
                if (en.repickLeft <= 0f && (!below || d2 > lob.range() * lob.range())) {
                    return CLIMB;
                }
                return null;
            }
        });
    }

    /** Picks a high place and a path to it; with none, the goal is where it stands. */
    private void plan(int e, World w) {
        Enemy en = w.get(e, Enemy.class);
        Senses s = w.get(e, Senses.class);
        EnemyKind.Lob lob = data.kind(en.kind).lob();
        w.transforms().getWorldPosition(e, at);
        en.goalX = at.x;
        en.goalZ = at.z;
        en.pathAt = 0;
        NavPath path = pathOf.get(e);
        if (path == null) {
            path = new NavPath();   // once for each Lobber
            pathOf.put(e, path);
        }
        path.clear();
        if (s.target == World.NONE || !w.isAlive(s.target)) {
            return;
        }
        w.transforms().getWorldPosition(s.target, target);
        if (aim.pick(at.x, at.z, target.x, target.y, target.z, lob.prefersHeight(), lob.searchRadius(), picked)
                && paths.find(agent, at.x, at.z, picked.x, picked.y, path)) {
            en.goalX = picked.x;
            en.goalZ = picked.y;
            en.pathAt = 1;
        }
    }

    /** Steers along the path; true when it is at its end. */
    private boolean follow(int e, World w) {
        Enemy en = w.get(e, Enemy.class);
        NavPath path = pathOf.get(e);
        w.transforms().getWorldPosition(e, at);
        Intent in = w.get(e, Intent.class);
        while (path != null && en.pathAt < path.size()) {
            float dx = path.x(en.pathAt) - at.x;
            float dz = path.z(en.pathAt) - at.z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < NEAR) {
                en.pathAt++;
                continue;
            }
            in.moveX = dx / d;
            in.moveZ = dz / d;
            boolean up = path.link(en.pathAt) == LinkKind.JUMP;
            boolean grounded = w.get(e, CharacterController.class).grounded;
            in.jump = up && grounded && d < 1.6f;
            in.jumpHeld = up;
            return false;
        }
        EnemyBrains.stop(w, e);
        return true;
    }

    /** Throws a bomb from its hand so that it comes down where the player stands after {@code lob.flight} seconds. */
    private void throwBomb(World w, int e, EnemyKind.Lob lob) {
        Transform t = w.get(e, Transform.class);
        float fx = target.x - at.x;
        float fz = target.z - at.z;
        float d = (float) Math.sqrt(fx * fx + fz * fz);
        if (d < 1e-3f) {
            return;
        }
        float sx = at.x + fx / d * AHEAD;
        CapsuleBody capsule = w.get(e, CapsuleBody.class);
        float sy = at.y + HAND * (capsule == null ? 1.7f : capsule.height) * t.scale.y;
        float sz = at.z + fz / d * AHEAD;
        velocity(sx, sy, sz, target.x, target.y, target.z, lob.flight(), throwVelocity);
        prefabs.spawn(w, lob.bomb(), sx, sy, sz, throwOverrides);   // in a system: its components come after it
    }

    /** The start velocity that carries a thrown thing from one point to another in {@code seconds}. */
    static Vector3 velocity(float fromX, float fromY, float fromZ, float toX, float toY, float toZ, float seconds,
            Vector3 out) {
        return out.set((toX - fromX) / seconds, (toY - fromY + 0.5f * GRAVITY * seconds * seconds) / seconds,
                (toZ - fromZ) / seconds);
    }

    /** Forgets a Lobber that is gone. */
    void forget(int e) {
        pathOf.remove(e);
    }
}
