package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.core.Phase;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.physics.RigidBody;

/**
 * Heavy soldiers behind a shield (F3-164). They walk straight at the player and turn slowly: the shield stops what comes
 * from the front, so one has to get round them, or throw something. Their brain's state is {@value #STATE}.
 */
public final class ShieldBearers extends EntitySystem {

    public static final String STATE = "shield";
    /** They come so near, in metres, and shoot from so far when they look within so many degrees. */
    private static final float NEAR = 5f;
    private static final float SHOOTS = 20f;
    private static final float LOOKS = 14f;
    private static final float AHEAD = 0.5f;

    private static final class Pair {
        int bearer;
        int shield;
        boolean let;
    }

    private final LevelPlay play;
    private final PrefabLibrary prefabs;
    private final Array<Pair> pairs = new Array<>();
    private final Vector3 forward = new Vector3();
    private final Vector3 goal = new Vector3();

    public ShieldBearers(LevelPlay play, PrefabLibrary prefabs) {
        super(Phase.FIXED, play.world.family(Brain.class));
        this.play = play;
        this.prefabs = prefabs;
        play.brains().state(STATE, advance());
    }

    /** Gives one its shield. */
    public void add(int bearer) {
        Pair p = new Pair();
        p.bearer = bearer;
        Vector3 at = play.at(bearer);
        p.shield = prefabs.spawn(play.world, "prefab.shield", at.x, at.y, at.z);
        play.world.get(bearer, Brain.class).state = STATE;
        pairs.add(p);
        follow(p);
    }

    public boolean isShield(int entity) {
        for (int i = 0; i < pairs.size; i++) {
            if (pairs.get(i).shield == entity) {
                return !pairs.get(i).let;
            }
        }
        return false;
    }

    public boolean isBearer(int entity) {
        for (int i = 0; i < pairs.size; i++) {
            if (pairs.get(i).bearer == entity) {
                return !pairs.get(i).let;
            }
        }
        return false;
    }

    @Override
    protected void process(int entity, float delta) {
        // all of them in end(): the shields of the dead have to fall too
    }

    @Override
    protected void end() {
        for (int i = pairs.size - 1; i >= 0; i--) {
            Pair p = pairs.get(i);
            if (p.let || !play.world.isAlive(p.shield)) {
                continue;
            }
            if (!play.world.isAlive(p.bearer)) {   // taken out of the level
                play.world.destroy(p.shield);
                p.let = true;
            } else if (play.soldiers.lives(p.bearer)) {
                follow(p);
            } else {
                p.let = true;
                fall(p.shield);
            }
        }
    }

    private void follow(Pair p) {
        Transform of = play.world.get(p.bearer, Transform.class);
        of.getForward(forward);
        Transform t = play.world.get(p.shield, Transform.class);
        t.position.set(of.position).mulAdd(forward, AHEAD).add(0f, 0.95f, 0f);
        t.rotation.set(of.rotation);
    }

    private void fall(int shield) {
        RigidBody old = play.world.get(shield, RigidBody.class);
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.DYNAMIC;
        body.halfExtents.set(old.halfExtents);
        body.mass = 14f;
        body.layer = 5;
        body.mask = 1;
        play.world.remove(shield, RigidBody.class);
        play.world.add(shield, body);
        play.world.get(shield, Transform.class).getForward(forward);
        body.startVelocity.set(forward).scl(0.8f);
    }

    /** Goes to where it saw the player last, and shoots past the shield when it looks there. */
    private AiState advance() {
        return new AiState() {
            @Override
            public String update(int entity, World w, float delta) {
                Senses s = w.get(entity, Senses.class);
                Intent in = w.get(entity, Intent.class);
                Walker walker = w.get(entity, Walker.class);
                Transform t = w.get(entity, Transform.class);
                in.firing = false;
                if (!s.aware) {
                    if (play.hunts(entity)) {
                        if (!walker.active || walker.target.dst2(play.at(play.player)) > 4f) {
                            walker.goTo(play.at(play.player));
                        }
                        return null;
                    }
                    walker.stop();
                    if (s.hears) {
                        in.faceX = s.heardX - t.position.x;
                        in.faceZ = s.heardZ - t.position.z;
                    }
                    return null;
                }
                float x = s.lastX - t.position.x;
                float z = s.lastZ - t.position.z;
                float far = (float) Math.sqrt(x * x + z * z);
                in.faceX = x;
                in.faceZ = z;
                if (s.seeing && far < NEAR) {
                    walker.stop();
                } else if (!walker.active || goal.set(s.lastX, t.position.y, s.lastZ).dst2(walker.target) > 1f) {
                    walker.goTo(new Vector3(s.lastX, w.isAlive(s.target) ? play.at(s.target).y : t.position.y, s.lastZ));
                }
                t.getForward(forward);
                float off = Math.abs(MathUtils.atan2(forward.x * z - forward.z * x, forward.x * x + forward.z * z))
                        * MathUtils.radiansToDegrees;
                if (s.seeing && far < SHOOTS && off < LOOKS && w.isAlive(s.target)) {
                    in.aimX = x;
                    in.aimZ = z;
                    in.aimY = play.at(s.target).y + 1f - t.position.y - 1.42f;
                    in.firing = true;
                }
                return null;
            }
        };
    }
}
