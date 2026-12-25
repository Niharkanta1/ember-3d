package dev.ember3d.games.tumble.boss;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.games.tumble.enemy.AreaFights;
import dev.ember3d.games.tumble.enemy.EnemyData;
import dev.ember3d.games.tumble.enemy.EnemyKind;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.Exploded;
import dev.ember3d.kit.physics.Explosion;
import dev.ember3d.kit.physics.Explosions;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.PathMover;
import java.util.Map;

/**
 * The Foreman's phases (F3-092), each fixed step, from {@code boss/foreman.json}:
 * <ol>
 *   <li><b>Barrels:</b> it stands in the ring, its armour shut, and has the racks roll a barrel at the player every
 *       {@code barrelEvery} seconds; {@code blastsToOpen} explosions within {@code blastRadius} of it open the
 *       armour.</li>
 *   <li><b>Stomps:</b> it walks at the player, stomps within {@code stompReach} every {@code stompEvery} seconds (a
 *       blast that throws more than it hurts, F3-088) and calls {@code call} Scuttlers every {@code callEvery}; shots
 *       count only from behind it or from {@code fromAbove} over it, as from the lifts.</li>
 *   <li><b>Rage</b> (at {@code until} of its health): faster, it throws scrap at the player; a barrel going off near it
 *       stuns it for {@code stunSeconds}, and then every shot counts {@code stunnedMultiplier} times.</li>
 * </ol>
 * Its armour is its {@code Health.damageMultiplier}, set each step. Its own stomps count for nothing. It keeps off the
 * lifts, the player's way above it.
 */
public final class ForemanSystem extends EntitySystem {

    private static final String STOMP = "explosion.stomp";
    /** It stops walking this far from the player, as a share of its stomp's reach. */
    private static final float CLOSE = 0.8f;
    /** It does not step where it would come this near a lift's middle, metres beyond its own radius. */
    private static final float LIFT_CLEARANCE = 1.6f;
    /** How far ahead it looks for a lift, metres. */
    private static final float LOOK_AHEAD = 1f;
    /** Scrap leaves its hands this high, metres. */
    private static final float HANDS = 5f;
    /** The enemies' layer, which its stomps do not reach (it would stomp itself). */
    private static final int ENEMY_LAYER = 1;
    private static final float GRAVITY = 9.81f;

    private final ForemanData data;
    private final EnemyData enemies;
    private final Explosions explosions;
    private final PrefabLibrary prefabs;
    private final AreaFights fights;
    private final BarrelRack racks;
    private final float rimHeight;
    private final Explosion stomp = new Explosion();
    private final Vector3 at = new Vector3();
    private final Vector3 target = new Vector3();
    private final Vector3 lift = new Vector3();
    private final Family lifts;
    private final Vector3 throwVelocity = new Vector3();
    private final Map<String, Object> throwOverrides = Map.of("RigidBody.startVelocity", throwVelocity);
    private int player = World.NONE;
    private int stomps;
    private int calls;
    private int throwsMade;

    public ForemanSystem(World world, EventBus events, ForemanData data, EnemyData enemies, Explosions explosions,
            PrefabLibrary prefabs, AreaFights fights, BarrelRack racks, float rimHeight) {
        super(Phase.FIXED, world.family(Foreman.class, Transform.class));
        this.data = data;
        this.enemies = enemies;
        this.explosions = explosions;
        this.prefabs = prefabs;
        this.fights = fights;
        this.racks = racks;
        this.rimHeight = rimHeight;
        lifts = world.family(PathMover.class, Transform.class);
        events.on(Exploded.class, this::exploded);
    }

    public void setPlayer(int player) {
        this.player = player;
    }

    @Override
    protected void process(int e, float delta) {
        Foreman f = world().get(e, Foreman.class);
        Health h = world().get(e, Health.class);
        Intent in = world().get(e, Intent.class);
        if (h == null || h.dead || in == null || player == World.NONE || !world().isAlive(player)) {
            return;
        }
        world().transforms().getWorldPosition(e, at);
        world().transforms().getWorldPosition(player, target);
        float dx = target.x - at.x;
        float dz = target.z - at.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        in.faceX = dx;
        in.faceZ = dz;
        if (f.phase == 1 && h.current <= data.rageAt * h.max) {
            f.phase = 2;
            f.throwLeft = data.throwEvery * 0.5f;
        }
        f.stunLeft = Math.max(0f, f.stunLeft - delta);
        CharacterController c = world().get(e, CharacterController.class);
        float speed = f.phase == 0 ? 0f : f.phase == 1 ? data.stompSpeed : data.rageSpeed;
        if (c != null) {
            c.speed = Math.max(0.01f, speed);
        }
        boolean walk = speed > 0f && f.stunLeft <= 0f && d > data.stompReach * CLOSE
                && !nearLift(e, at.x + dx / d * LOOK_AHEAD, at.z + dz / d * LOOK_AHEAD);
        in.moveX = walk ? dx / d : 0f;
        in.moveZ = walk ? dz / d : 0f;
        switch (f.phase) {
            case 0 -> barrels(f, delta);
            case 1 -> stomps(e, f, d, delta);
            default -> rage(e, f, delta);
        }
        armour(e, f, h, dx, dz);
    }

    private void barrels(Foreman f, float delta) {
        f.barrelLeft -= delta;
        if (f.barrelLeft <= 0f) {
            racks.release(f.rack++, target.x, target.z, rimHeight);
            f.barrelLeft = data.barrelEvery;
        }
    }

    private void stomps(int e, Foreman f, float d, float delta) {
        f.stompLeft -= delta;
        if (f.stompLeft <= 0f && d <= data.stompReach) {
            Explosion values = explosions.defined(STOMP);
            if (values != null) {
                stomp.set(values);
                stomp.centre.set(at);
                stomp.owner = e;
                stomp.mask = ~(1 << ENEMY_LAYER);
                explosions.explode(stomp);
                stomps++;
            }
            f.stompLeft = data.stompEvery;
        }
        f.callLeft -= delta;
        if (f.callLeft <= 0f) {
            call();
            calls++;
            f.callLeft = data.callEvery;
        }
    }

    /** Calls Scuttlers around it, as many as fit under the enemies' limit. */
    private void call() {
        EnemyKind scuttler = enemies.kind("scuttler");
        if (scuttler == null) {
            return;
        }
        for (int i = 0; i < data.call && fights.alive() < enemies.maxAlive(); i++) {
            float angle = i * MathUtils.PI2 / data.call;
            fights.bring(scuttler, at.x + 3.5f * MathUtils.cos(angle), at.z + 3.5f * MathUtils.sin(angle), -1);
        }
    }

    private void rage(int e, Foreman f, float delta) {
        if (f.stunLeft > 0f) {
            return;
        }
        f.throwLeft -= delta;
        if (f.throwLeft <= 0f) {
            float fx = at.x;
            float fy = at.y + HANDS;
            float fz = at.z;
            float d = Math.max(1f, target.dst(fx, fy, fz));
            float t = d / data.throwSpeed;
            throwVelocity.set((target.x - fx) / t, (target.y - fy + 0.5f * GRAVITY * t * t) / t, (target.z - fz) / t);
            prefabs.spawn(world(), data.scrap, fx, fy, fz, throwOverrides);   // its components come after this step
            f.throwLeft = data.throwEvery;
            throwsMade++;
        }
    }

    /** Its armour by its phase and where the player stands. */
    private void armour(int e, Foreman f, Health h, float dx, float dz) {
        if (f.phase == 0) {
            h.damageMultiplier = 0;
            return;
        }
        if (f.stunLeft > 0f) {
            h.damageMultiplier = data.stunnedMultiplier;
            return;
        }
        float yaw = world().get(e, Transform.class).rotation.getYaw();
        float toPlayer = MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees;
        float off = Math.abs(((toPlayer - yaw) % 360f + 540f) % 360f - 180f);   // 0 in front, 180 behind
        boolean behind = off >= 180f - data.behindDegrees / 2f;
        boolean above = target.y >= at.y + data.fromAbove;
        h.damageMultiplier = behind || above ? 1 : 0;
    }

    /**
     * Whether its body at (x, z) would touch a lift: it keeps off them, which are the player's way above it (the spec's
     * non-goal: enemies ride platforms only when they happen to stand on them).
     */
    private boolean nearLift(int e, float x, float z) {
        CapsuleBody body = world().get(e, CapsuleBody.class);
        float reach = (body == null ? 1f : body.radius * world().get(e, Transform.class).scale.x) + LIFT_CLEARANCE;
        IntArray all = lifts.entities();
        for (int i = 0; i < all.size; i++) {
            world().transforms().getWorldPosition(all.get(i), lift);
            float lx = lift.x - x;
            float lz = lift.z - z;
            if (lx * lx + lz * lz < reach * reach) {
                return true;
            }
        }
        return false;
    }

    /** Stomps, calls for Scuttlers and throws of scrap so far. */
    public int stomps() {
        return stomps;
    }

    public int calls() {
        return calls;
    }

    public int throwsMade() {
        return throwsMade;
    }

    private void exploded(Exploded x) {
        if (family().size() == 0) {
            return;
        }
        int e = family().entities().get(0);
        if (x.owner() == e || !world().isAlive(e)) {
            return;
        }
        Foreman f = world().get(e, Foreman.class);
        world().transforms().getWorldPosition(e, at);
        if (at.dst2(x.x(), x.y(), x.z()) > data.blastRadius * data.blastRadius) {
            return;
        }
        if (f.phase == 0 && ++f.blasts >= data.blastsToOpen) {
            f.phase = 1;
            f.stompLeft = data.stompEvery;
            f.callLeft = data.callEvery * 0.5f;
        } else if (f.phase == 2) {
            f.stunLeft = Math.max(f.stunLeft, data.stunSeconds);
        }
    }
}
