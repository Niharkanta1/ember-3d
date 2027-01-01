package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandSettings;
import dev.ember3d.land.LandStreamer;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.TerrainData;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The solid ground of a land across the edge of two pieces (F3-183, criterion 2). */
class LandBodiesTest {

    @TempDir
    Path folder;

    private static float hill(float x, float z) {
        return (float) (3 * Math.sin(x * 0.05) * Math.cos(z * 0.04) + 0.1f * x);
    }

    private GdxAssets files() throws Exception {
        StringBuilder manifest = new StringBuilder("{ \"version\": 1, \"assets\": [ { \"id\": \"land.two\", \"path\": "
                + "\"two.land.json\", \"type\": \"json\", \"group\": \"global\" }");
        for (int p = 0; p < 2; p++) {
            TerrainData data = new TerrainData(64, 64, 1f, -20f, 20f);
            for (int z = 0; z <= 64; z++) {
                for (int x = 0; x <= 64; x++) {
                    data.setHeight(x, z, hill((p - 1) * 64 + x, z - 32));
                }
            }
            Files.write(folder.resolve(p + ".terrain"), data.write());
            Files.writeString(folder.resolve(p + ".terrain.json"), "{ \"version\": 1, \"data\": \"heights." + p
                    + "\" }");
            Files.writeString(folder.resolve(p + ".map.json"), "{ \"version\": 5, \"objects\": [], \"terrain\": { "
                    + "\"map\": \"terrain." + p + "\" } }");
            for (String[] f : new String[][] {{"map", ".map.json", "json"}, {"terrain", ".terrain.json", "json"},
                    {"heights", ".terrain", "binary"}}) {
                manifest.append(", { \"id\": \"" + f[0] + "." + p + "\", \"path\": \"" + p + f[1] + "\", \"type\": \""
                        + f[2] + "\", \"group\": \"piece" + p + "\" }");
            }
        }
        Files.writeString(folder.resolve("two.land.json"),
                "{ \"version\": 1, \"piece\": 64, \"maps\": [[\"map.0\", \"map.1\"]] }");
        GdxAssets out = new GdxAssets(AssetManifest.parse(manifest.append(" ] }").toString(), "test"),
                path -> Gdx.files.absolute(folder.resolve(path).toString()));
        out.loadGroup("global").finish();
        return out;
    }

    @Test
    void raysAndRollingThingsAgreeWithTheDrawnGroundAcrossAnEdge() throws Exception {
        try (Models models = new Models(); Scene scene = models.scene()) {
            GdxAssets assets = files();
            Land land = Land.read(assets, "land.two");
            LandSettings settings = LandSettings.defaults();
            LevelLoader loader = new LevelLoader(assets, new PrefabLibrary(models.registry, assets,
                    new DefaultEventBus(true)));
            LandStreamer streamer = new LandStreamer(scene.world, new DefaultEventBus(true), land, loader, settings);
            streamer.prime(0f, 0f);
            scene.physics.makeBodies();
            CastHit hit = new CastHit();
            for (float z = -30f; z < 30f; z += 1.3f) {
                for (float x : new float[] {-0.4f, -0.01f, 0.01f, 0.4f}) {
                    assertThat(scene.physics.raycast(new Vector3(x, 15f, z), new Vector3(0f, -1f, 0f), 40f, ~0, hit))
                            .as("no gap at " + x + ", " + z).isTrue();
                    assertThat(hit.point.y).isCloseTo(land.heightAt(x, z), within(0.01f));
                }
            }
            int ball = scene.world.create();
            Transform t = new Transform();
            t.teleport(-8f, hill(-8f, 2f) + 0.55f, 2f);
            scene.world.add(ball, t);
            RigidBody body = new RigidBody();
            body.type = RigidBody.Type.DYNAMIC;
            body.shape = RigidBody.Shape.SPHERE;
            body.radius = 0.5f;
            scene.world.add(ball, body);
            scene.physics.step(1f / 60f);
            float jolt = 0f;
            for (int i = 0; i < 240 && t.position.x < 8f; i++) {
                Vector3 v = scene.physics.getVelocity(ball, new Vector3());
                scene.physics.setVelocity(ball, 5f, v.y, 0f);
                scene.physics.step(1f / 60f);
                if (Math.abs(t.position.x) < 2f) {
                    jolt = Math.max(jolt, Math.abs(t.position.y - land.heightAt(t.position.x, t.position.z) - 0.5f));
                }
            }
            assertThat(t.position.x).as("it is over").isGreaterThan(7f);
            assertThat(jolt).as("it neither sinks in nor jumps").isLessThan(0.08f);
            streamer.dispose();
            assertThat(scene.physics.raycast(new Vector3(3f, 15f, 3f), new Vector3(0f, -1f, 0f), 40f, ~0, hit))
                    .isFalse();
            assets.dispose();
        }
    }
}
