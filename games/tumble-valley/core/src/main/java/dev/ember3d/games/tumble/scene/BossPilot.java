package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.boss.ForemanFight;
import dev.ember3d.games.tumble.weapon.Arsenal;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.Explosive;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.PathMover;
import java.util.Locale;

/**
 * F3-094's boss run, as {@code ForemanPhasesTest}'s scripted fight: the salvager, who takes no damage, walks into the
 * arena; while the Foreman's armour is shut, shoots each barrel rolled from the racks as it passes the Foreman, then
 * rides the east lift and shoots the Foreman's shoulders from above until it falls, or for {@link #MOST_SECONDS}.
 * Counts from the fight's start.
 */
final class BossPilot implements RunPilot {

    /** Where the salvager stands in the arena's map: south of the Foreman, so the barrels roll past it. */
    private static final float ENTER_X = 40f;
    private static final float ENTER_Z = 9f;
    /** The arena map's east lift. */
    private static final float LIFT_X = 35f;
    private static final float LIFT_Z = 10f;
    /** Barrels within this of the Foreman are shot: inside its 8 m. */
    private static final float BARREL_REACH = 7.5f;
    /** From the lift its shoulders show over the edge: 1.6 times its middle's height (as the test). */
    private static final float SHOULDERS = 1.6f;
    private static final float MOST_SECONDS = 240f;
    /** Seconds to walk in before giving up. */
    private static final float ENTER_SECONDS = 20f;

    private final World world;
    private final ForemanFight boss;
    private final Arsenal arsenal;
    private final int player;
    private final Vector3 enter = new Vector3();
    private final Vector3 lift = new Vector3();
    private final Vector3 gun = new Vector3();
    private final Vector3 aim = new Vector3();
    private final Vector3 p = new Vector3();
    private int liftEntity = World.NONE;
    private String result = "under way";
    private float clock;
    private boolean done;

    BossPilot(World world, ForemanFight boss, Arsenal arsenal, int player) {
        this.world = world;
        this.boss = boss;
        this.arsenal = arsenal;
        this.player = player;
        boss.arena().place().toWorld(ENTER_X, 0f, ENTER_Z, enter);
        boss.arena().place().toWorld(LIFT_X, 0f, LIFT_Z, lift);
        arsenal.equip(TumbleWeapons.BLASTER);
    }

    @Override
    public boolean update(float delta) {
        if (done) {
            return false;
        }
        RunMoves.invulnerable(world, player);
        clock += delta;
        if (!boss.begun()) {
            RunMoves.hold(world, player, enter);
            if (clock > ENTER_SECONDS) {
                return end("the fight did not begin");
            }
            return false;
        }
        if (boss.defeated() || boss.foreman() == World.NONE) {
            return end("the Foreman beaten");
        }
        if (clock > MOST_SECONDS) {
            return end("the Foreman not beaten in " + (int) MOST_SECONDS + " s");
        }
        int foreman = boss.foreman();
        world.transforms().getWorldPosition(foreman, p);
        if (boss.phase() == 0) {
            int barrel = barrelNear(p);
            if (barrel != World.NONE) {
                world.transforms().getWorldPosition(barrel, aim);
                aim.y += 0.1f;   // it lies on its side
                fire();
            }
            return false;
        }
        ride();
        CapsuleBody body = world.get(foreman, CapsuleBody.class);
        float middle = body.height * world.get(foreman, Transform.class).scale.y * 0.5f;
        aim.set(p.x, p.y + middle * SHOULDERS, p.z);
        fire();
        return false;
    }

    /** Stands on the lift, stepping back onto it when it has moved away. */
    private void ride() {
        if (liftEntity == World.NONE) {
            liftEntity = liftNear();
            if (liftEntity == World.NONE) {
                return;
            }
        }
        Vector3 top = world.transforms().getWorldPosition(liftEntity, gun);
        Vector3 me = world.get(player, Transform.class).position;
        if (Math.abs(me.x - top.x) > 0.9f || Math.abs(me.z - top.z) > 0.9f || me.y < top.y - 0.2f) {
            world.get(player, Transform.class).teleport(top.x, top.y + 0.15f, top.z);
        }
    }

    private void fire() {
        world.transforms().getWorldPosition(player, gun);
        gun.y += RunMoves.GUN_HEIGHT;
        arsenal.fire(player, gun, aim);
    }

    private int barrelNear(Vector3 at) {
        IntArray all = world.family(Explosive.class, Transform.class).entities();
        for (int i = 0; i < all.size; i++) {
            int b = all.get(i);
            Vector3 q = world.transforms().getWorldPosition(b, aim);
            Health h = world.get(b, Health.class);
            if (q.dst(at.x, q.y, at.z) < BARREL_REACH && h != null && !h.dead) {
                return b;
            }
        }
        return World.NONE;
    }

    private int liftNear() {
        IntArray all = world.family(PathMover.class, Transform.class).entities();
        for (int i = 0; i < all.size; i++) {
            Vector3 q = world.transforms().getWorldPosition(all.get(i), aim);
            if (q.dst(lift.x, q.y, lift.z) < 1f) {
                return all.get(i);
            }
        }
        return World.NONE;
    }

    private boolean end(String how) {
        done = true;
        result = how;
        RunMoves.LOG.info(outcome());
        return true;
    }

    @Override
    public boolean measuring() {
        return boss.begun() && !done;
    }

    @Override
    public String outcome() {
        return String.format(Locale.ROOT, "boss: %s after %.0f s, %d barrels from the racks, phase %d", result, clock,
                boss.racks().released(), boss.phase());
    }
}
