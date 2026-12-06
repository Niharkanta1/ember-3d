package dev.ember3d.demo.arena;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The arena without rendering, input or sound (F3-033 tests): the room from {@link ArenaLayout}, its navigation grid,
 * the demo's prefab files and the systems {@code ArenaScene} wires, in its order, at one 1/60 s step per frame.
 */
final class ArenaWorld {

    static final float DT = 1f / 60f;

    /** The demo's JSON assets (prefabs), read from {@code assets/} by the manifest's paths. */
    static final class PrefabFiles implements Assets {
        final Map<String, String> paths = new HashMap<>();
        final Map<String, JsonValue> loaded = new HashMap<>();

        PrefabFiles() {
            for (JsonValue a = json("manifest.json").get("assets").child; a != null; a = a.next) {
                paths.put(a.getString("id"), a.getString("path"));
            }
        }

        static JsonValue json(String path) {
            try {
                return new JsonReader().parse(Files.readString(Path.of("assets", path), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(loaded.computeIfAbsent(id, i -> json(paths.get(i))));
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
            return paths.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return paths.containsKey(id);
        }
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final PrefabFiles assets = new PrefabFiles();
    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibrary prefabs;
    final Collision collision = new Collision(world, events);
    final HealthSystem health = new HealthSystem(world, events);
    final NavGrid grid = new NavGrid(ArenaScene.GRID, ArenaScene.GRID, ArenaScene.CELL, -ArenaLayout.HALF,
            -ArenaLayout.HALF);
    final EnemyStates states = new EnemyStates(health);
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    /** The room and its grid only. */
    ArenaWorld() {
        new ArenaComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        ArenaLayout.build(world);
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(ArenaScene.AGENT_RADIUS).build(grid);
    }

    /** Adds the scene's systems (no input, rendering, particles or sound). */
    ArenaWorld systems() {
        BrainSystem brains = new BrainSystem(world);
        states.register(brains);
        ProjectileSystem projectiles = new ProjectileSystem(world, time, prefabs, events, collision, health, null);
        world.addSystem(new PerceptionSystem(world, collision));
        world.addSystem(brains);
        world.addSystem(new SwarmSystem(world, collision, grid));
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
        return this;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    int spawn(String prefab, float x, float z) {
        return prefabs.spawn(world, prefab, x, 0f, z);
    }
}
