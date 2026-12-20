package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.boss.ForemanData;
import dev.ember3d.games.tumble.boss.ForemanFight;
import dev.ember3d.games.tumble.enemy.AreaFights;
import dev.ember3d.games.tumble.enemy.EnemyData;
import dev.ember3d.games.tumble.enemy.ValleyEnemies;
import dev.ember3d.games.tumble.ui.ValleyHud;
import dev.ember3d.games.tumble.weapon.ValleyCombat;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.Ragdolls;
import dev.ember3d.render.GraphicsLevel;

/**
 * The valley's enemies and its boss in a playing scene (F3-092): makes both and their systems, which must be added
 * before the {@code CharacterControllerSystem} and the animation systems, and the ragdolls the dead fall as; tells them
 * the player, gives a fight up when the player dies, and
 * shows the Foreman's health while it is fought.
 */
final class ValleyFoes {

    /** Enemies are out of sight beyond the screen's edge plus this, metres. */
    private static final float SIGHT_MARGIN = 1.5f;

    /** Ragdolls at once on phones and lower levels; at the highest graphics level, as demo-ground (F3-089). */
    private static final int RAGDOLLS = 3;
    private static final int RAGDOLLS_HIGH = 6;

    private final ValleyEnemies enemies;
    private final Ragdolls ragdolls;
    private final ForemanFight boss;
    private boolean announced;

    ValleyFoes(EngineContext context, World world, Physics physics, ValleyCombat combat, ValleyWorld valley) {
        Camera camera = context.renderer().camera();
        AreaFights.Sight sight = (x, y, z) -> camera.frustum.sphereInFrustum(x, y, z, SIGHT_MARGIN);
        EnemyData data = EnemyData.read(context.assets());
        enemies = new ValleyEnemies(world, context.events(), physics, context.prefabs(), data, valley,
                combat.health(), sight);
        boss = new ForemanFight(world, context.events(), valley,
                ForemanData.read(context.assets().get("boss.foreman", JsonValue.class)), data, context.prefabs(),
                combat.explosions(), enemies.fights());
        world.addSystem(boss.system());
        // the dead fall as ragdolls (F3-089), posed by the animation until then: before the animation systems
        ragdolls = new Ragdolls(physics, context.assets(), context.events());
        ragdolls.maxRagdolls = context.renderer().graphicsLevel() == GraphicsLevel.HIGH ? RAGDOLLS_HIGH : RAGDOLLS;
        world.addSystem(ragdolls);
    }

    void setPlayer(int player, float x, float z) {
        enemies.setPlayer(player);
        boss.setPlayer(player);
        enemies.prime(x, z);
    }

    /** Each frame after the valley's update. */
    void update(float playerX, float playerZ, float delta, ValleyHud hud) {
        enemies.update(playerX, playerZ);
        boss.update(delta);
        boolean fighting = boss.begun() && !boss.defeated();
        hud.boss(fighting, boss.health());
        if (boss.defeated() && !announced) {
            announced = true;
            hud.notice("The Foreman is down");
        }
    }

    /** The player died: the fight under way starts again when the player comes back. */
    void playerDied() {
        enemies.fights().abandon();
        boss.abandon();
    }

    Ragdolls ragdolls() {
        return ragdolls;
    }

    ValleyEnemies enemies() {
        return enemies;
    }

    ForemanFight boss() {
        return boss;
    }
}
