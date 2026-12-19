package dev.ember3d.kit.physics;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.ProjectileImpact;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Team;
import java.lang.reflect.Proxy;
import java.util.List;

/** {@link Ground} with a shooter's weapons and health. */
final class Shooting implements AutoCloseable {

    final Ground g = new Ground();
    final HealthSystem health = new HealthSystem(g.world, g.events);
    final ProjectileSystem projectiles;
    final WeaponSystem weapons;
    final Weapon gun = new Weapon();

    Shooting() {
        JsonValue bullet = new JsonReader().parse("{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> bullet;
                    case "contains", "isLoaded" -> true;
                    case "path" -> args[0];
                    case "generation" -> method.getReturnType() == long.class ? (Object) 0L : (Object) 0;
                    default -> throw new AssertionError(method.getName());
                });
        PrefabLibrary prefabs = new PrefabLibrary(new ComponentRegistry(), assets, g.events);
        projectiles = new ProjectileSystem(g.world, new TimeState(Ground.STEP), prefabs, g.events,
                new PhysicsShots(g.physics), health, null);
        weapons = new WeaponSystem(g.world, projectiles);
        g.world.addSystem(weapons);
        g.world.addSystem(projectiles);
        g.world.addSystem(health);
        gun.projectile = "bullet";
        gun.radius = 0f;
        gun.speed = 30f;
    }

    /** A character that can be hurt. */
    int target(float x, float y, float z, int team) {
        int entity = g.hero(x, y, z);
        g.world.add(entity, new Team()).id = team;
        g.world.add(entity, new Hurtbox());
        g.world.add(entity, new Health()).invulnerableSeconds = 0f;
        return entity;
    }

    int health(int entity) {
        Health h = g.world.get(entity, Health.class);
        return h.current < 0 ? h.max : h.current;
    }

    int fire(float x, float y, float z, float dirX, float dirY, float dirZ) {
        return projectiles.fire(gun, World.NONE, x, y, z, dirX, dirY, dirZ);
    }

    List<ProjectileImpact> impacts() {
        return g.sent(ProjectileImpact.class);
    }

    Transform at(int entity) {
        return g.at(entity);
    }

    @Override
    public void close() {
        g.close();
    }
}
