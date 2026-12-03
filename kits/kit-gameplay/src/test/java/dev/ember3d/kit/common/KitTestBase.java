package dev.ember3d.kit.common;


import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared set-up for the kit tests (F3-008): a world, events, prefabs from memory and a fixed-step loop. */
abstract class KitTestBase {

    static final float DT = 1f / 60f;

    /** Prefabs served from memory. */
    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();

        void prefab(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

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

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final FakeAssets assets = new FakeAssets();
    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibrary prefabs;
    final HealthSystem health = new HealthSystem(world, events);
    final List<Object> seen = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    KitTestBase() {
        CommonKit.register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        world.addSystem(health);
        for (Class<?> type : List.of(Damaged.class, Died.class, ZoneEntered.class, ZoneExited.class, Spawned.class,
                SpawnerFinished.class)) {
            events.onGlobal(type, seen::add);
        }
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    int body(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        return e;
    }

    int target(float x, float z, int team) {
        int e = body(x, z);
        Health h = world.add(e, new Health());
        h.max = 3;
        h.invulnerableSeconds = 0.5f;
        world.add(e, new Team()).id = team;
        return e;
    }

    long count(Class<?> type) {
        return seen.stream().filter(type::isInstance).count();
    }
}
