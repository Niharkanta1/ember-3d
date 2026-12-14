package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.LevelLoader;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link LevelRoomBuilder}'s checks (F3-039). Building rooms needs glTF files, so it is checked in demo-world
 * (I3-470).
 */
class LevelRoomBuilderTest {

    /** A manifest that lists only some IDs. */
    record Listed(Set<String> listed) implements Assets {
        @Override
        public <T> T get(String id, Class<T> type) {
            throw new UnsupportedOperationException();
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
            return listed.contains(id);
        }

        @Override
        public boolean contains(String id) {
            return listed.contains(id);
        }
    }

    @Test
    void everyMissingPiecePrefabIsReported() {
        Assets assets = new Listed(Set.of("prefab.door"));
        PrefabLibrary prefabs = new PrefabLibrary(new ComponentRegistry(), assets, new DefaultEventBus(false));
        LevelLoader loader = new LevelLoader(assets, prefabs);
        ProcgenRules rules = TestModules.rules("""
                { "version": 1, "rooms": [2, 3], "modules": ["room.a"],
                  "pieces": { "door": "prefab.door", "locked": "prefab.locked", "cap": "prefab.wall" } }""");

        ProcgenException e = catchThrowableOfType(ProcgenException.class,
                () -> new LevelRoomBuilder(loader, prefabs, rules));

        assertThat(e.problems()).containsExactly(
                "the locked piece \"prefab.locked\" is not in the manifest",
                "the cap piece \"prefab.wall\" is not in the manifest");
    }

    @Test
    void aKindWithoutAPrefabPlacesNothing() {
        Assets assets = new Listed(Set.of());
        PrefabLibrary prefabs = new PrefabLibrary(new ComponentRegistry(), assets, new DefaultEventBus(false));
        LevelRoomBuilder builder = new LevelRoomBuilder(new LevelLoader(assets, prefabs), prefabs, TestModules.rules());

        assertThat(builder.buildPiece(new dev.ember3d.ecs.World(false), RoomBuilder.Piece.CAP, 0f, 0f, 0f))
                .isEqualTo(dev.ember3d.ecs.World.NONE);
    }
}
