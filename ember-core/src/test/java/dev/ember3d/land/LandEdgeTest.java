package dev.ember3d.land;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.Model;
import dev.ember3d.testing.Garbage;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Heights, rays and pictures over the edges between pieces (F3-183, criteria 1 and 2). */
class LandEdgeTest {

    @TempDir
    Path folder;

    @Test
    void heightsAndRaysAgreeOnBothSidesOfAnEdge() throws Exception {
        try (LandFixture f = new LandFixture(folder, 4, 2).write(0, null, true).open()) {
            LandStreamer streamer = f.streamer(40f, 60f, 3f);
            streamer.prime(0f, 0f);
            assertThat(streamer.loaded()).isEqualTo(4);
            Vector3 hit = new Vector3();
            for (float z = -60f; z < 60f; z += 1.7f) {
                float before = f.land.heightAt(-0.001f, z);
                assertThat(f.land.heightAt(0f, z)).isCloseTo(before, within(0.01f));
                assertThat(f.land.heightAt(0.001f, z)).isCloseTo(before, within(0.01f));
                for (float x : new float[] {-0.3f, 0f, 0.3f}) {
                    assertThat(f.land.raycast(new Vector3(x, 30f, z), new Vector3(0f, -1f, 0f), 60f, hit)).isTrue();
                    assertThat(hit.y).isCloseTo(f.land.heightAt(x, z), within(0.01f));
                }
            }
            assertThat(f.land.isExact(64f, 0f)).as("the edge of the loaded part").isTrue();
            assertThat(f.land.heightAt(64f, 3f)).isCloseTo(LandFixture.hill(64f, 3f), within(0.01f));
            streamer.dispose();
        }
    }

    @Test
    void slantingRaysGoThroughSeveralPiecesAndIntoTheFarView() throws Exception {
        try (LandFixture f = new LandFixture(folder, 4, 2).write(0, null, true).open()) {
            LandStreamer streamer = f.streamer(20f, 60f, 3f);
            streamer.prime(-90f, -30f);
            Random random = new Random(5);
            Vector3 from = new Vector3();
            Vector3 way = new Vector3();
            Vector3 hit = new Vector3();
            int met = 0;
            int far = 0;
            for (int i = 0; i < 400; i++) {
                from.set(-125f + random.nextFloat() * 80f, 9f + random.nextFloat() * 8f, -60f + random.nextFloat()
                        * 120f);
                way.set(random.nextFloat(), -0.05f - random.nextFloat() * 0.3f, random.nextFloat() - 0.5f);
                boolean hits = f.land.raycast(from, way, 400f, hit);
                Vector3 at = new Vector3();
                boolean expected = false;
                float step = f.land.isExact(from.x, from.z) ? 0.02f : 0.05f;
                way.nor();
                for (float t = 0f; t < 400f && !expected; t += step) {
                    at.set(way).scl(t).add(from);
                    float ground = f.land.heightAt(at.x, at.z);
                    expected = !Float.isNaN(ground) && at.y < ground;
                    if (Float.isNaN(ground)) {
                        break;
                    }
                }
                if (expected != hits) {
                    // only where the ray grazes a top or the land's edge
                    assertThat(Math.abs(hits ? hit.y - f.land.heightAt(hit.x, hit.z) : 0f)).isLessThan(0.05f);
                    continue;
                }
                if (hits) {
                    met++;
                    far += f.land.isExact(hit.x, hit.z) ? 0 : 1;
                    assertThat(hit.y).isCloseTo(f.land.heightAt(hit.x, hit.z), within(0.02f));
                }
            }
            assertThat(met).isGreaterThan(200);
            assertThat(far).as("in the far view").isGreaterThan(30);
            assertThat(f.land.raycast(new Vector3(-300f, 5f, 0f), new Vector3(-1f, -0.1f, 0f), 500f, hit)).isFalse();
            assertThat(f.land.raycast(new Vector3(-300f, 40f, 0f), new Vector3(1f, -0.2f, 0f), 900f, hit)).isTrue();
            assertThat(hit.x).isGreaterThan(-128f);
            streamer.dispose();
        }
    }

    /** The light would show each edge if the normals differed. */
    @Test
    void theDrawnEdgesHaveTheSamePlacesAndNormals() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 2).write(0, null, true).open()) {
            LandStreamer streamer = f.streamer(100f, 160f, 3f);
            streamer.prime(0f, 0f);
            Map<String, float[]> seen = new HashMap<>();
            int shared = 0;
            for (int p = 0; p < 4; p++) {
                int entity = f.land.level(p % 2, p / 2).find("terrain 0,0");
                Vector3 at = f.world.get(entity, Transform.class).position;
                Mesh mesh = f.assets.get(f.world.get(entity, Model.class).asset, SceneAsset.class).scene.model.meshes
                        .first();
                int stride = mesh.getVertexSize() / 4;
                float[] v = new float[mesh.getNumVertices() * stride];
                mesh.getVertices(v);
                int normal = mesh.getVertexAttribute(com.badlogic.gdx.graphics.VertexAttributes.Usage.Normal)
                        .offset / 4;
                for (int i = 0; i < v.length; i += stride) {
                    float x = v[i] + at.x;
                    float z = v[i + 2] + at.z;
                    float[] now = {v[i + 1], v[i + normal], v[i + normal + 1], v[i + normal + 2]};
                    float[] before = seen.put(x + "/" + z, now);
                    if (before != null) {
                        shared++;
                        for (int k = 0; k < 4; k++) {
                            assertThat(now[k]).as("at " + x + ", " + z).isCloseTo(before[k], within(0.002f));
                        }
                    }
                }
            }
            assertThat(shared).isGreaterThan(250);
            streamer.dispose();
        }
    }

    @Test
    void askingAndStandingStillMakeNoGarbage() throws Exception {
        try (LandFixture f = new LandFixture(folder, 4, 2).write(3, null, true).open()) {
            LandStreamer streamer = f.streamer(40f, 60f, 3f);
            streamer.prime(0f, 0f);
            Vector3 from = new Vector3(-100f, 20f, 4f);
            Vector3 way = new Vector3(1f, -0.1f, 0.1f);
            Vector3 hit = new Vector3();
            Runnable frame = () -> {
                streamer.update(1f, 1f);
                f.land.heightAt(3f, 4f);
                f.land.heightAt(120f, 4f);
                f.land.raycast(from, way, 300f, hit);
            };
            Garbage.fewest(1, 20_000, frame);
            assertThat(Garbage.fewest(4, 1_000, frame)).isLessThan(1_000L);
            streamer.dispose();
        }
    }
}
