package dev.ember3d.kit.combat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Team;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared set-up for the combat kit tests (F3-029): a world with planar collision, health, a projectile prefab
 * ("bullet", a Transform only), a recording {@link Decals} and a fixed-step loop of one 1/60 s step per frame.
 */
abstract class CombatTestBase {

    static final float DT = 1f / 60f;

    /** Prefabs served from memory. */
    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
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
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }
    }

    /** Records decals: x, y, z, normal x, normal z. */
    static final class RecordingDecals implements Decals {
        final List<float[]> spawned = new ArrayList<>();
        final List<DecalStyle> styles = new ArrayList<>();

        @Override
        public int spawn(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
                float rotation) {
            spawned.add(new float[] {x, y, z, normalX, normalZ});
            styles.add(style);
            return spawned.size();
        }

        @Override
        public boolean despawn(int handle) {
            return false;
        }

        @Override
        public void clear() {
            spawned.clear();
        }

        @Override
        public int count() {
            return spawned.size();
        }

        @Override
        public int capacity() {
            return 256;
        }

        @Override
        public void setCapacity(int capacity) {
        }
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final FakeAssets assets = new FakeAssets();
    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibrary prefabs;
    final Collision collision = new Collision(world, events);
    final HealthSystem health = new HealthSystem(world, events);
    final RecordingDecals decals = new RecordingDecals();
    final DecalStyle scorch = new DecalStyle("texture.scorch");
    final ProjectileSystem projectiles;
    final WeaponSystem weapons;
    final ShotQueries shots;
    final List<Object> seen = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    CombatTestBase() {
        this(null);
    }

    /** With {@code shots} instead of the planar collision for projectiles, if it is not null. */
    CombatTestBase(ShotQueries shots) {
        this.shots = shots;
        CommonKit.register(registry);
        CombatKit.register(registry);
        assets.files.put("bullet", new JsonReader().parse("{ \"version\": 1, \"components\": { \"Transform\": {} } }"));
        prefabs = new PrefabLibrary(registry, assets, events);
        projectiles = (shots == null
                ? new ProjectileSystem(world, time, prefabs, events, collision, health, decals)
                : new ProjectileSystem(world, time, prefabs, events, shots, health, decals))
                .decalStyle("scorch", scorch);
        weapons = new WeaponSystem(world, projectiles);
        world.addSystem(weapons);
        world.addSystem(projectiles);
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
        events.onGlobal(ProjectileImpact.class, seen::add);
        events.onGlobal(Damaged.class, seen::add);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    /** A wall box centred at (x, z). */
    int wall(float x, float z, float halfX, float halfZ) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        return e;
    }

    /** A hurtable mover of a team, radius 0.4, 3 health. */
    int body(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Mover());
        world.add(e, new Team()).id = team;
        world.add(e, new Hurtbox());
        Health h = world.add(e, new Health());
        h.max = 3;
        h.invulnerableSeconds = 0f;
        return e;
    }

    /** A shooter of a team at (x, z) with a weapon firing "bullet" (not firing yet). */
    int shooter(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Team()).id = team;
        world.add(e, new Weapon()).projectile = "bullet";
        return e;
    }

    Weapon weapon(int e) {
        return world.get(e, Weapon.class);
    }

    Transform transform(int e) {
        return world.get(e, Transform.class);
    }

    Health healthOf(int e) {
        return world.get(e, Health.class);
    }

    <T> List<T> seen(Class<T> type) {
        return seen.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
