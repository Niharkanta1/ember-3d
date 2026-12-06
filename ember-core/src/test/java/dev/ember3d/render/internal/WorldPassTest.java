package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.LogSink;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The world pass's messages for a wrong Model (F3-010, "Misuse"); resolving needs no GL. */
class WorldPassTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "global" },
              { "id": "model.column", "path": "models/column.gltf", "type": "model", "group": "level2" },
              { "id": "tex.square", "path": "square.png", "type": "texture", "group": "global" }
            ] }
            """;

    private final World world = new World(true);
    private final List<String> errors = new ArrayList<>();
    private final LogSink sink = (level, category, message, error) -> {
        if (level == LogLevel.ERROR) {
            errors.add(message);
        }
    };
    private GdxAssets assets;
    private int crate;

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void setUp() {
        LogConfig.resetToDefaults();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink(sink);
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"), RESOLVER);
        assets.loadGroup("global").finish();
        crate = world.create();
        world.setName(crate, "crate-3");
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
        LogConfig.resetToDefaults();
    }

    private WorldPass pass(boolean devMode) {
        WorldPass pass = new WorldPass(devMode);
        pass.bind(world, assets);
        return pass;
    }

    @Test
    void resolvesALoadedModel() {
        assertThat(pass(true).resolve(crate, "model.crate")).isSameAs(assets.get("model.crate", Object.class));
    }

    @Test
    void anUnknownIdNamesTheEntityAndTheClosestIds() {
        assertThatThrownBy(() -> pass(true).resolve(crate, "model.crat"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Model on entity " + crate + " ('crate-3') names 'model.crat'")
                .hasMessageContaining("model.crate");
    }

    @Test
    void aModelOfAnUnloadedGroupNamesTheGroup() {
        assertThatThrownBy(() -> pass(true).resolve(crate, "model.column"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("names 'model.column'")
                .hasMessageContaining("level2");
    }

    @Test
    void anAssetOfAnotherTypeIsRejected() {
        assertThatThrownBy(() -> pass(true).resolve(crate, "tex.square"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("names 'tex.square'")
                .hasMessageContaining("Texture");
    }

    @Test
    void aModelWithoutAnIdSaysSo() {
        assertThatThrownBy(() -> pass(true).resolve(crate, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Model on entity " + crate + " ('crate-3') has no asset ID");
    }

    @Test
    void releaseBuildsSkipTheEntityAndLogOncePerId() {
        WorldPass pass = pass(false);

        for (int frame = 0; frame < 3; frame++) {
            assertThat(pass.resolve(crate, "model.crat")).isNull();
            assertThat(pass.resolve(crate, "model.column")).isNull();
        }

        assertThat(errors).hasSize(2);
        assertThat(errors.get(0)).contains("names 'model.crat', which is not in the manifest");
        assertThat(errors.get(1)).contains("names 'model.column', which is not loaded");
    }
}
