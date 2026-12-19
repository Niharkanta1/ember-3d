package dev.ember3d.demo.ground;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitFlashSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.physics.AimMode;
import dev.ember3d.kit.physics.Breakable;
import dev.ember3d.kit.physics.Effects;
import dev.ember3d.kit.physics.Exploded;
import dev.ember3d.kit.physics.Explosions;
import dev.ember3d.kit.physics.HeightAim;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.physics.PropBreakSystem;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.physics.Physics;

/**
 * Shooting over uneven ground (F3-084): the player fires where they face, up or down at the figure nearest to that way,
 * and shots push crates and barrels, which break (F3-087); barrels explode and set each other off (F3-088). Make it
 * before the {@code PhysicsSystem} and add {@link #explosions()} after it.
 */
final class ShotShow {

    /** The gun over the player's feet, in metres. */
    private static final float GUN = 1.2f;
    private static final int PLAYER_TEAM = 1;
    /** Where the figures stand, seen from the player: degrees aside and metres away. */
    private static final float[][] TARGETS = {{-25f, 7f}, {-8f, 11f}, {10f, 8f}, {24f, 12f}, {0f, 15f}};
    private static final float[][] PROPS = {{-14f, 5f}, {-10f, 5.5f}, {2f, 5f}, {5f, 5.5f}, {18f, 5f}, {21f, 5.5f}};

    private final World world;
    private final EngineContext context;
    private final WeaponSystem weapons;
    private final HeightAim aim;
    private final PropBreakSystem breaks;
    private final Explosions explosions;
    private int exploded;
    private float worstBlastMillis;
    private final IntArray made = new IntArray();
    private final IntArray figures = new IntArray();
    private final Vector3 gun = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 point = new Vector3();

    ShotShow(World world, EngineContext context, Physics physics, LootRoller loot) {
        this.world = world;
        this.context = context;
        HealthSystem health = new HealthSystem(world, context.events());
        ProjectileSystem projectiles = new ProjectileSystem(world, context.time(), context.prefabs(),
                context.events(), new PhysicsShots(physics), health, null);
        weapons = new WeaponSystem(world, projectiles);
        aim = new HeightAim(world, physics);
        world.addSystem(weapons);
        world.addSystem(projectiles);
        world.addSystem(health);
        // crates and barrels, scattered or set up, break into pieces that fade (F3-087)
        PieceSettings pieces = new PieceSettings();
        pieces.warm = 16;   // pieces of each kind made ahead, so the first breaks make no entities
        breaks = new PropBreakSystem(world, physics, context.prefabs(), context.events(), health, pieces)
                .particles(context.particles()).audio(context.audio()).drops(loot);
        world.addSystem(breaks);
        // barrels explode with the values of explosion.barrel, four at most in a step on every device (F3-088)
        explosions = new Explosions(world, physics, context.events(), health,
                Effects.of(context.particles(), context.audio(), world), 4);
        explosions.defineAll(context.assets());
        context.events().on(Exploded.class, e -> exploded++);
        world.addSystem(new HitFlashSystem(world, context.events()));
    }

    /** Gives the player a gun. */
    void arm(int player) {
        world.add(player, new Team()).id = PLAYER_TEAM;
        Weapon w = world.add(player, new Weapon());
        w.projectile = "prefab.shot";
        w.speed = 40f;
        w.range = 40f;
        w.radius = 0f;
        w.rate = 8f;
        w.push = 60f;
        w.knockback = 0.3f;
        w.loudness = 25f;
        w.mask = PieceSettings.withoutDebris(~0);   // shots pass the pieces of broken props
        world.add(player, new Health());   // nothing hurts it, but only the living are hunted
    }

    /** Sets figures, crates and barrels up on the ground before the player; the ones of the last time go. */
    void setUp(Ground ground, int player) {
        clear();
        for (float[] t : TARGETS) {
            int figure = place(ground, player, "prefab.target", t, 0.05f);
            if (figure != World.NONE) {
                figures.add(figure);
            }
        }
        for (int i = 0; i < PROPS.length; i++) {
            place(ground, player, i % 2 == 0 ? "prefab.crate" : "prefab.barrel", PROPS[i], 0.4f);
        }
    }

    /** Takes away what was set up. */
    void clear() {
        for (int i = 0; i < made.size; i++) {
            if (world.isAlive(made.get(i))) {
                world.destroy(made.get(i));
            }
        }
        made.clear();
        figures.clear();
    }

    private int place(Ground ground, int player, String prefab, float[] at, float above) {
        Transform t = world.get(player, Transform.class);
        t.getForward(way);
        float angle = MathUtils.atan2(way.x, way.z) * MathUtils.radiansToDegrees + at[0];
        float x = t.position.x + MathUtils.sinDeg(angle) * at[1];
        float z = t.position.z + MathUtils.cosDeg(angle) * at[1];
        float h = ground.heightAt(x, z);
        if (Float.isNaN(h)) {
            return World.NONE;
        }
        int entity = context.prefabs().spawn(world, prefab, x, h + above, z);
        made.add(entity);
        return entity;
    }

    /** Aims and fires while the action is held. */
    void update(int player) {
        if (!context.input().pressed("fire")) {
            return;
        }
        Transform t = world.get(player, Transform.class);
        t.getForward(way);
        gun.set(t.position).add(0f, GUN, 0f);
        aim.aim(player, gun, null, way.x, way.z, AimMode.UNDER_POINTER_AND_SNAP, point);
        weapons.fireAt(player, gun, point);
    }

    /** The figures of the last time that still stand. */
    int standing() {
        int count = 0;
        for (int i = 0; i < figures.size; i++) {
            count += world.isAlive(figures.get(i)) ? 1 : 0;
        }
        return count;
    }

    /** Breaks the {@code count} props nearest to the player in one frame. */
    void breakNearby(int player, int count) {
        Vector3 at = world.get(player, Transform.class).position;
        IntArray props = world.family(Breakable.class).entities();
        Integer[] order = new Integer[props.size];
        for (int i = 0; i < order.length; i++) {
            order[i] = props.get(i);
        }
        java.util.Arrays.sort(order, (a, b) -> Float.compare(world.get(a, Transform.class).position.dst2(at),
                world.get(b, Transform.class).position.dst2(at)));
        for (int i = 0; i < Math.min(count, order.length); i++) {
            breaks.breakProp(order[i]);
        }
    }

    /** The explosions, to add after the {@code PhysicsSystem}: they read the bodies where its step left them. */
    Explosions explosions() {
        return explosions;
    }

    /**
     * Props broken, the cost of the last frame's breaks and the pieces about, and the explosions with the most a step of
     * them cost, for the caption.
     */
    String breakStatus() {
        if (breaks.brokenCount() == 0 && exploded == 0) {
            return "";
        }
        worstBlastMillis = Math.max(worstBlastMillis, explosions.lastMillis());
        return String.format(java.util.Locale.ROOT,
                "props broken %d, last %d in %.2f ms, pieces %d | explosions %d, worst step %.2f ms",
                breaks.brokenCount(), breaks.lastBreakCount(), breaks.lastBreakMillis(), breaks.pieceCount(),
                exploded, worstBlastMillis);
    }

    int setUpCount() {
        return figures.size;
    }
}
