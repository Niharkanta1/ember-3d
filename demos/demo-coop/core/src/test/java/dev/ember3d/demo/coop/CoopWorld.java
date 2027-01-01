package dev.ember3d.demo.coop;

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
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** The game with its own map, prefabs and waves and scripted people, without picture and sound (F3-182). */
final class CoopWorld {

    /** The demo's JSON files, by the manifest. */
    private static final class JsonFiles implements Assets {
        final Map<String, String> paths = new HashMap<>();
        final Map<String, String> types = new HashMap<>();
        final Map<String, JsonValue> loaded = new HashMap<>();

        JsonFiles() {
            for (JsonValue a = json("manifest.json").get("assets").child; a != null; a = a.next) {
                paths.put(a.getString("id"), a.getString("path"));
                types.put(a.getString("id"), a.getString("type"));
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
        public String type(String id) {
            return types.get(id);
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
    final TimeState time = new TimeState(1f / 60f);
    final CoopGame game;
    private final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    CoopWorld(int people, boolean help, long seed) {
        ComponentRegistry registry = new ComponentRegistry();
        new CoopComponents().register(registry);
        JsonFiles assets = new JsonFiles();
        game = new CoopGame(world, events, assets, new PrefabLibrary(registry, assets, events), seed);
        world.addSystem(new CoopBot(game, help));
        game.addSystems(events, time, null);
        for (int seat = 0; seat < people; seat++) {
            game.join(seat);
        }
    }

    void frame() {
        loop.frame();
        game.update(1f / 60f);
    }

    /** Plays to the end, or for so many minutes at most. */
    CoopGame.State play(float minutes) {
        for (int i = 0; i < minutes * 3600f && game.state() == CoopGame.State.PLAYING; i++) {
            frame();
        }
        return game.state();
    }
}
