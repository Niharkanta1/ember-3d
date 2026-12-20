package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.Exploded;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;

/**
 * The Bruiser (F3-092): heavy, slow and armoured in front. Its states: {@code stalk} swarms towards the player and
 * {@code charge}s when it is within range and in sight; a charge runs straight at where the player was, shoves the
 * props in its way towards it and hits the player once, then it must {@code rest}.
 *
 * <p>As a system, each fixed step it sets every Bruiser's armour by where the player stands, as the player's shots
 * come from there: hits from within {@code armour.frontDegrees} of where it faces cost nothing, from behind as much as
 * they say, and while it is stunned {@code armour.stunnedMultiplier} times as much. It stuns any enemy with a
 * {@code stun} for {@code stun.seconds} when an explosion goes off within {@code stun.blastRadius}, or when a prop of
 * at least {@code stun.propMass} kg comes at it faster than {@code stun.propSpeed}. Allocates nothing.
 */
public final class BruiserCharge extends EntitySystem {

    static final String STALK = "stalk";
    static final String CHARGE = "charge";
    static final String REST = "rest";
    /** Props within this many metres in front of a charge are shoved. */
    private static final float SHOVE_REACH = 1.3f;
    /** A charge that moves slower than this after its first part has run into something, m/s. */
    private static final float STUCK_SPEED = 1f;
    private static final float STUCK_AFTER = 0.35f;
    /** The share of a shove that goes up, so props leave the ground. */
    private static final float SHOVE_LIFT = 0.35f;
    /** Props within this many metres of its capsule can stun it. */
    private static final float PROP_REACH = 0.9f;
    private static final int PROP_MASK = PieceSettings.withoutDebris(~0);

    private final EnemyData data;
    private final EnemyBrains brains;
    private final Physics physics;
    private final IntArray near = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 other = new Vector3();
    private int player = World.NONE;
    private final Vector3 velocity = new Vector3();

    public BruiserCharge(World world, EventBus events, EnemyData data, EnemyBrains brains, Physics physics) {
        super(Phase.FIXED, world.family(Enemy.class, Brain.class, Transform.class));
        this.data = data;
        this.brains = brains;
        this.physics = physics;
        events.on(Exploded.class, this::exploded);
    }

    public void register(BrainSystem brainSystem) {
        brainSystem.state(STALK, new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                if (!s.aware) {
                    return EnemyBrains.IDLE;
                }
                Enemy en = w.get(e, Enemy.class);
                EnemyKind.Charge charge = data.kind(en.kind).charge();
                en.cooldown -= dt;
                if (charge != null && en.cooldown <= 0f && s.seeing && s.target != World.NONE
                        && distance2(w, e, s.target) <= charge.range() * charge.range()) {
                    return CHARGE;
                }
                return null;
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
            }
        });
        brainSystem.state(CHARGE, new AiState() {
            @Override
            public void enter(int e, World w) {
                Enemy en = w.get(e, Enemy.class);
                Senses s = w.get(e, Senses.class);
                CharacterController c = w.get(e, CharacterController.class);
                if (en.baseSpeed < 0f) {
                    en.baseSpeed = c.speed;
                }
                c.speed = data.kind(en.kind).charge().speed();
                w.transforms().getWorldPosition(e, at);
                if (s.target != World.NONE && w.isAlive(s.target)) {
                    w.transforms().getWorldPosition(s.target, other);
                } else {
                    other.set(at).add(MathUtils.sinDeg(w.get(e, Transform.class).rotation.getYaw()), 0f,
                            MathUtils.cosDeg(w.get(e, Transform.class).rotation.getYaw()));
                }
                float dx = other.x - at.x;
                float dz = other.z - at.z;
                float d = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dz * dz));
                en.goalX = dx / d;
                en.goalZ = dz / d;
                en.hit = World.NONE;
            }

            @Override
            public String update(int e, World w, float dt) {
                Enemy en = w.get(e, Enemy.class);
                Senses s = w.get(e, Senses.class);
                EnemyKind.Charge charge = data.kind(en.kind).charge();
                Intent in = w.get(e, Intent.class);
                in.moveX = en.goalX;
                in.moveZ = en.goalZ;
                shove(w, e, en, charge);
                if (s.target != World.NONE && en.hit == World.NONE && brains.touching(w, e, s.target, 0.3f)) {
                    brains.hit(w, e, s.target, charge.damage(), charge.knockback());
                    en.hit = s.target;
                    return REST;
                }
                Brain b = w.get(e, Brain.class);
                CharacterController c = w.get(e, CharacterController.class);
                float speed = (float) Math.sqrt(c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z);
                boolean stuck = b.stateTime > STUCK_AFTER && speed < STUCK_SPEED;
                return b.stateTime >= charge.seconds() || stuck ? REST : null;
            }

            @Override
            public void exit(int e, World w) {
                Enemy en = w.get(e, Enemy.class);
                w.get(e, CharacterController.class).speed = en.baseSpeed;
                en.cooldown = data.kind(en.kind).charge().rest();
                EnemyBrains.stop(w, e);
            }
        });
        brainSystem.state(REST, (e, w, dt) -> {
            EnemyBrains.stop(w, e);
            Enemy en = w.get(e, Enemy.class);
            en.cooldown -= dt;
            return en.cooldown <= 0f ? STALK : null;
        });
    }

    /** Pushes the dynamic bodies just in front of a charge the way it runs, each that is not yet moving that way. */
    private void shove(World w, int e, Enemy en, EnemyKind.Charge charge) {
        w.transforms().getWorldPosition(e, at);
        float r = EnemyBrains.radius(w, e);
        other.set(at.x + en.goalX * (r + SHOVE_REACH * 0.5f), at.y + 0.6f, at.z + en.goalZ * (r + SHOVE_REACH * 0.5f));
        int found = physics.overlapSphere(other, SHOVE_REACH, PROP_MASK, near);
        for (int i = 0; i < found; i++) {
            int body = near.get(i);
            RigidBody rb = w.get(body, RigidBody.class);
            if (rb == null || rb.type != RigidBody.Type.DYNAMIC) {
                continue;
            }
            physics.getVelocity(body, velocity);
            if (velocity.x * en.goalX + velocity.z * en.goalZ < charge.speed() * 0.5f) {
                physics.addImpulse(body, en.goalX * charge.shove(), charge.shove() * SHOVE_LIFT,
                        en.goalZ * charge.shove());
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        Enemy en = world().get(entity, Enemy.class);
        EnemyKind kind = data.kind(en.kind);
        if (kind == null) {
            return;
        }
        if (kind.stun() != null && en.stunLeft <= 0f && struckByProp(entity, kind.stun())) {
            EnemyBrains.stun(world(), entity, kind.stun().seconds(), world().get(entity, Brain.class));
        }
        if (kind.armour() != null) {
            armour(entity, en, kind.armour());
        }
    }

    /** The player, whose place sets the armour when a Bruiser has not seen it. */
    public void setPlayer(int player) {
        this.player = player;
    }

    private void armour(int e, Enemy en, EnemyKind.Armour armour) {
        Health h = world().get(e, Health.class);
        Senses s = world().get(e, Senses.class);
        if (h == null) {
            return;
        }
        if (en.stunLeft > 0f) {
            h.damageMultiplier = armour.stunnedMultiplier();
            return;
        }
        int seen = s != null && s.target != World.NONE && world().isAlive(s.target) ? s.target : player;
        if (seen == World.NONE || !world().isAlive(seen)) {
            h.damageMultiplier = 0;
            return;
        }
        world().transforms().getWorldPosition(e, at);
        world().transforms().getWorldPosition(seen, other);
        float yaw = world().get(e, Transform.class).rotation.getYaw();
        float toPlayer = MathUtils.atan2(other.x - at.x, other.z - at.z) * MathUtils.radiansToDegrees;
        float off = Math.abs(((toPlayer - yaw) % 360f + 540f) % 360f - 180f);
        h.damageMultiplier = off <= armour.frontDegrees() / 2f ? 0 : 1;
    }

    private boolean struckByProp(int e, EnemyKind.Stun stun) {
        world().transforms().getWorldPosition(e, at);
        float r = EnemyBrains.radius(world(), e);
        other.set(at.x, at.y + 1f, at.z);
        int found = physics.overlapSphere(other, r + PROP_REACH, PROP_MASK, near);
        for (int i = 0; i < found; i++) {
            int body = near.get(i);
            RigidBody rb = world().get(body, RigidBody.class);
            if (rb == null || rb.type != RigidBody.Type.DYNAMIC || (rb.mass > 0f && rb.mass < stun.propMass())) {
                continue;
            }
            physics.getVelocity(body, velocity);
            world().transforms().getWorldPosition(body, other);
            float dx = at.x - other.x;
            float dz = at.z - other.z;
            float d = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dz * dz));
            if ((velocity.x * dx + velocity.z * dz) / d >= stun.propSpeed()) {   // coming at it, fast
                return true;
            }
        }
        return false;
    }

    private void exploded(Exploded x) {
        World w = world();
        if (w == null) {
            return;
        }
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Enemy en = w.get(e, Enemy.class);
            EnemyKind kind = data.kind(en.kind);
            if (kind == null || kind.stun() == null || !w.isAlive(e)) {
                continue;
            }
            w.transforms().getWorldPosition(e, at);
            float r = kind.stun().blastRadius();
            if (at.dst2(x.x(), x.y(), x.z()) <= r * r) {
                EnemyBrains.stun(w, e, kind.stun().seconds(), w.get(e, Brain.class));
            }
        }
    }

    private static float distance2(World w, int a, int b) {
        Vector3 pa = w.get(a, Transform.class).position;
        Vector3 pb = w.get(b, Transform.class).position;
        float dx = pa.x - pb.x;
        float dz = pa.z - pb.z;
        return dx * dx + dz * dz;
    }
}
