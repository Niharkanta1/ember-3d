package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import org.junit.jupiter.api.Test;

/**
 * F3-030's worked example: GD3-001's chaser, shooter and spreader written as {@link AiState}s, in the test room with
 * a wall across its middle (x from -6 to 6 at z = 0). Each starts south of the wall with the player hidden north of
 * it, at (0, 6); the player then steps out to (9, 0).
 */
class AiWorkedExampleTest extends AiTestBase {

    /** One prefab, "bullet": a Transform only. */
    record Bullet(JsonValue json) implements Assets {
        @Override
        public <T> T get(String asset, Class<T> type) {
            return type.cast(json);
        }

        @Override
        public TextureRegion region(String asset) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String asset) {
            return asset.equals("bullet");
        }

        @Override
        public boolean contains(String asset) {
            return asset.equals("bullet");
        }
    }

    final ProjectileSystem projectiles;
    final int player;
    final Vector3 from = new Vector3();
    final Vector3 to = new Vector3();

    AiWorkedExampleTest() {
        ComponentRegistry registry = new ComponentRegistry();
        CommonKit.register(registry);
        CombatKit.register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry,
                new Bullet(new JsonReader().parse("{ \"version\": 1, \"components\": { \"Transform\": {} } }")),
                events);
        projectiles = new ProjectileSystem(world, time, prefabs, events, collision, health, null);
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);

        wall(0f, 0f, 6f, 0.3f);
        buildGrid();
        player = player(0f, 6f);
        world.add(player, new Hurtbox());
        Health h = world.get(player, Health.class);
        h.max = 1_000;
        h.current = 1_000;
        h.invulnerableSeconds = 0f;

        // each archetype idles until aware, then attacks (the idle states are registered below)
        // the chaser swarms while aware
        brains.state("chase", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                return w.get(e, Senses.class).aware ? null : "idle chaser";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
            }
        });
        // the shooter keeps its distance (its swarm stops at 6 m) and fires bursts while it sees the target
        brains.state("shoot", new AiState() {
            @Override
            public void enter(int e, World w) {
                w.get(e, Swarm.class).active = true;
            }

            @Override
            public String update(int e, World w, float dt) {
                Senses s = w.get(e, Senses.class);
                aimAtTarget(e, s);
                w.get(e, Intent.class).firing = s.seeing;
                return s.aware ? null : "idle shooter";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Swarm.class).active = false;
                w.get(e, Intent.class).firing = false;
            }
        });
        // the spreader stands and fires its spinning ring while aware
        brains.state("spread", new AiState() {
            @Override
            public String update(int e, World w, float dt) {
                w.get(e, Intent.class).firing = w.get(e, Senses.class).aware;
                return w.get(e, Senses.class).aware ? null : "idle spreader";
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Intent.class).firing = false;
            }
        });
        for (String[] idle : new String[][] {{"idle chaser", "chase"}, {"idle shooter", "shoot"},
                {"idle spreader", "spread"}}) {
            String attack = idle[1];
            brains.state(idle[0], (e, w, dt) -> w.get(e, Senses.class).aware ? attack : null);
        }
    }

    void aimAtTarget(int e, Senses s) {
        Intent in = world.get(e, Intent.class);
        if (s.target == World.NONE) {
            return;
        }
        world.transforms().getWorldPosition(e, from);
        world.transforms().getWorldPosition(s.target, to);
        in.aimX = to.x - from.x;
        in.aimZ = to.z - from.z;
    }

    /** An enemy south of the wall at (x, -6) with a swarm switched off, a brain in {@code state}. */
    int enemy(float x, String state) {
        int e = swarmer(x, -6f);
        world.get(e, Swarm.class).active = false;
        world.add(e, new Brain()).state = state;
        return e;
    }

    Weapon gun(int e) {
        Weapon w = world.add(e, new Weapon());
        w.projectile = "bullet";
        return w;
    }

    int damageTaken() {
        return 1_000 - world.get(player, Health.class).current;
    }

    @Test
    void theChaserWaitsUntilItSeesThePlayerThenReachesItAroundTheWall() {
        int chaser = enemy(0f, "idle chaser");
        frames(60);
        assertThat(world.get(chaser, Brain.class).state).isEqualTo("idle chaser");
        assertThat(transform(chaser).position.z).isCloseTo(-6f, within(1e-3f));

        transform(player).teleport(9f, 0f, 0f);   // steps out past the wall's end
        frames(10);
        assertThat(world.get(chaser, Brain.class).state).isEqualTo("chase");
        transform(player).teleport(0f, 0f, 6f);   // and back: remembered, followed around the wall
        float closest = Float.MAX_VALUE;
        for (int i = 0; i < 600 && closest > 1f; i++) {
            frames(1);
            closest = distance(chaser, player);
        }
        assertThat(closest).isLessThan(1f);
        assertThat(world.get(chaser, Brain.class).state).isEqualTo("chase");
    }

    @Test
    void theShooterKeepsSixMetresAndFiresBurstsWhileItSeesThePlayer() {
        int shooter = enemy(0f, "idle shooter");
        senses(shooter).range = 20f;
        world.get(shooter, Swarm.class).stopDistance = 6f;
        Weapon w = gun(shooter);
        w.rate = 1f;
        w.burst = 3;
        frames(60);
        assertThat(w.shots).isZero();

        transform(player).teleport(9f, 0f, 0f);
        frames(300);
        assertThat(world.get(shooter, Brain.class).state).isEqualTo("shoot");
        assertThat(distance(shooter, player)).isCloseTo(6f, within(0.2f));
        assertThat(w.shots).isGreaterThanOrEqualTo(12);   // four or more bursts of three in five seconds
        assertThat(damageTaken()).isGreaterThanOrEqualTo(6);
    }

    @Test
    void theSpreaderStandsAndFiresASpinningRingWhileAware() {
        int spreader = enemy(-2f, "idle spreader");
        senses(spreader).range = 20f;
        Weapon w = gun(spreader);
        w.count = 8;
        w.arc = 360f;
        w.spin = 15f;
        w.rate = 2f;
        w.range = 10f;
        transform(player).teleport(9f, 0f, 0f);
        frames(120);
        assertThat(world.get(spreader, Brain.class).state).isEqualTo("spread");
        assertThat(w.shots).isGreaterThanOrEqualTo(3);
        assertThat(transform(spreader).position.x).isCloseTo(-2f, within(1e-3f));   // never moved

        transform(player).teleport(0f, 0f, 6f);   // hidden: firing stops once the memory runs out
        frames(240);
        int shots = w.shots;
        assertThat(world.get(spreader, Brain.class).state).isEqualTo("idle spreader");
        frames(60);
        assertThat(w.shots).isEqualTo(shots);
    }
}
