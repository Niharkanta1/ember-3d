package dev.ember3d.demo.arena;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.render.Model;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The demo's setup and content (F3-033): config, manifest, prefabs, bindings and sounds. */
class ArenaDemoTest {

    final ArenaWorld arena = new ArenaWorld();
    final Map<String, String> manifest = arena.assets.paths;

    @Test
    void configUsesTheToonShaderTheArenaSceneTheKitsAndItsBindings() {
        EngineConfig config = ArenaDemo.config(false);

        assertThat(config.defaultShader).isEqualTo("ember.toon");
        assertThat(config.firstScene.get()).isInstanceOf(ArenaScene.class);
        assertThat(config.components).isInstanceOf(ArenaComponents.class);
        assertThat(manifest).containsKey(config.inputBindings);
        assertThat(ArenaDemo.config(true).debugOverlayVisibleAtStart).isTrue();
        config.validate();
    }

    @Test
    void everyManifestPathExists() {
        assertThat(manifest).isNotEmpty();
        for (String path : manifest.values()) {
            assertThat(Path.of("assets", path)).exists();
        }
        assertThat(Path.of("assets", "models", "KayKit-License.txt")).exists();
    }

    @Test
    void everyPrefabLoadsWithTheKitsComponentsAndPointsAtAssetsInTheManifest() {
        for (String id : manifest.keySet()) {
            if (!id.startsWith("prefab.")) {
                continue;
            }
            int e = arena.spawn(id, 0f, 0f);
            Model m = arena.world.get(e, Model.class);
            assertThat(m).as(id).isNotNull();
            assertThat(manifest).as(id).containsKey(m.asset);
            if (m.material != null) {
                assertThat(manifest).as(id).containsKey(m.material);
            }
            Weapon w = arena.world.get(e, Weapon.class);
            if (w != null) {
                assertThat(manifest).as(id).containsKeys(w.projectile, w.fireSound, w.impactSound);
            }
        }
        for (String id : Waves.ARCHETYPES) {
            int e = arena.spawn(id, 0f, 0f);
            assertThat(arena.world.get(e, Brain.class).state).startsWith("idle ");
            assertThat(arena.world.get(e, Health.class).invulnerableSeconds).isZero();
        }
    }

    @Test
    void theBindingsHaveEveryActionTheSceneUsesAndTouchControls() {
        JsonValue input = ArenaWorld.PrefabFiles.json(manifest.get("input.arena"));
        JsonValue gameplay = input.get("contexts").get("gameplay");
        for (String action : new String[] {"fire", "dodge", "pause", "restart", "grid"}) {
            assertThat(gameplay.get("actions").has(action)).as(action).isTrue();
        }
        assertThat(gameplay.get("axes").has("move")).isTrue();
        assertThat(gameplay.get("axes").has("aim")).isTrue();
        JsonValue touch = input.get("touchControls");
        assertThat(touch.get("joystick").getString("axis")).isEqualTo("move");
        assertThat(touch.get("aimStick").getString("fire")).isEqualTo("fire");
        assertThat(touch.get("buttons").child.getString("action")).isEqualTo("dodge");
    }

    @Test
    void soundsAreSmallMonoWavs() throws IOException {
        int sounds = 0;
        for (Map.Entry<String, String> a : manifest.entrySet()) {
            if (!a.getKey().startsWith("sfx.")) {
                continue;
            }
            sounds++;
            byte[] wav = Files.readAllBytes(Path.of("assets", a.getValue()));
            ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
            assertThat(new String(wav, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("RIFF");
            assertThat(b.getShort(22)).as(a.getKey()).isEqualTo((short) 1);   // channels: mono, so it is positional
            assertThat(wav.length).as(a.getKey()).isLessThan(64 * 1024);
        }
        assertThat(sounds).isEqualTo(5);
    }
}
