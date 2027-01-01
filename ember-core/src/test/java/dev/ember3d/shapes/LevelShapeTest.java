package dev.ember3d.shapes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.MeshData;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.SolidParts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Greybox shapes (F3-170, part 1): their faces, what is solid of them and how files have them. */
class LevelShapeTest {

    private static final LevelShape.Opening DOOR = new LevelShape.Opening(-3f, 0f, 1f, 2.1f, "prefab.door");
    private static final LevelShape.Opening WINDOW = new LevelShape.Opening(2f, 1f, 1.5f, 1.2f, null);

    /** Each with its volume in cubic metres. */
    private static Map<LevelShape, Double> all() {
        Map<LevelShape, Double> out = new HashMap<>();
        out.put(LevelShape.box(4f, 1f, 2f), 8.0);
        out.put(LevelShape.box(0.01f, 0.01f, 0.01f), 1e-6);
        out.put(LevelShape.ramp(2f, 3f, 4f), 12.0);
        out.put(LevelShape.stairs(2f, 3f, 4f, 1), 24.0);
        out.put(LevelShape.stairs(2f, 3f, 4f, 15), 12.8);
        out.put(LevelShape.stairs(2f, 3f, 4f, 200), 12.06);
        out.put(LevelShape.cylinder(1f, 2f, 3), 2 * 1.299);
        out.put(LevelShape.cylinder(1f, 2f, 64), 2 * 32 * Math.sin(Math.PI / 32));
        // Outer minus inner; both of legs and half a polygon round the circle.
        out.put(LevelShape.arch(4f, 3f, 0.5f, 0.5f, 8), 0.5 * (4 * 1 + 4 * 4 * Math.sin(Math.PI / 8) / 1
                - (3 * 1 + 4 * 1.5 * 1.5 * Math.sin(Math.PI / 8))));
        out.put(LevelShape.arch(4f, 1f, 1f, 0.2f, 16), 8 * Math.sin(Math.PI / 16) * (2 * 1 - 1.8 * 0.8));
        out.put(LevelShape.prism(new float[] {0, 0, 0, 4, 2, 4, 2, 2, 4, 2, 4, 0}, 1f), 12.0);
        out.put(LevelShape.prism(new float[] {4, 0, 4, 2, 2, 2, 2, 4, 0, 4, 0, 0}, 1f), 12.0);   // the other way
        out.put(LevelShape.wall(12f, 3f, 0.2f, List.of()), 7.2);
        out.put(LevelShape.wall(12f, 3f, 0.2f, List.of(DOOR, WINDOW)), 0.2 * (36 - 2.1 - 1.8));
        return out;
    }

    @Test
    void eachIsClosedLooksOutwardAndHasItsVolume() {
        all().forEach((shape, volume) -> {
            Map<String, Integer> edges = new HashMap<>();
            double[] sum = {0};
            for (MeshData mesh : shape.meshes()) {
                mesh.check(shape.toString());
                triangles(mesh, (a, b, c) -> {
                    sum[0] += a.dot(b.cpy().crs(c)) / 6.0;
                    edge(edges, a, b);
                    edge(edges, b, c);
                    edge(edges, c, a);
                });
            }
            assertThat(sum[0]).as("volume of %s", shape).isCloseTo(volume, within(Math.max(volume * 2e-3, 1e-9)));
            assertThat(edges.values()).as("open edges of %s", shape).containsOnly(0);
        });
    }

    private static void edge(Map<String, Integer> edges, Vector3 a, Vector3 b) {
        edges.merge(key(a) + ">" + key(b), 1, Integer::sum);
        edges.merge(key(b) + ">" + key(a), -1, Integer::sum);
    }

    private static String key(Vector3 v) {
        return Math.round(v.x * 5e3f) + "," + Math.round(v.y * 5e3f) + "," + Math.round(v.z * 5e3f);
    }

    private interface Triangle {
        void at(Vector3 a, Vector3 b, Vector3 c);
    }

    private static void triangles(MeshData mesh, Triangle each) {
        for (int i = 0; i < mesh.indexCount; i += 3) {
            Vector3[] p = new Vector3[3];
            for (int j = 0; j < 3; j++) {
                int k = (mesh.indices[i + j] & 0xffff) * 3;
                p[j] = new Vector3(mesh.positions[k], mesh.positions[k + 1], mesh.positions[k + 2]);
            }
            each.at(p[0], p[1], p[2]);
        }
    }

    @Test
    void normalsAreThoseOfTheTrianglesAndTexturesAreInMetres() {
        for (LevelShape shape : all().keySet()) {
            MeshData mesh = shape.meshes().get(0);
            for (int i = 0; i < mesh.indexCount; i += 3) {
                int a = mesh.indices[i] & 0xffff;
                int b = mesh.indices[i + 1] & 0xffff;
                Vector3 pa = new Vector3(mesh.positions[a * 3], mesh.positions[a * 3 + 1], mesh.positions[a * 3 + 2]);
                Vector3 pb = new Vector3(mesh.positions[b * 3], mesh.positions[b * 3 + 1], mesh.positions[b * 3 + 2]);
                Vector3 n = new Vector3(mesh.normals[a * 3], mesh.normals[a * 3 + 1], mesh.normals[a * 3 + 2]);
                assertThat(n.len()).isCloseTo(1f, within(1e-4f));
                assertThat(pb.cpy().sub(pa).nor().dot(n)).as("%s", shape).isCloseTo(0f, within(2e-3f));
                float du = mesh.uvs[a * 2] - mesh.uvs[b * 2];
                float dv = mesh.uvs[a * 2 + 1] - mesh.uvs[b * 2 + 1];
                assertThat((float) Math.sqrt(du * du + dv * dv)).as("%s", shape).isCloseTo(pa.dst(pb), within(2e-3f));
            }
        }
    }

    @Test
    void aTextureStandsUprightFromTheLowerCornerAndCanBeMoved() {
        // The face at +Z of a box: right is +X, up is +Y, and pictures have their first row above.
        LevelShape box = LevelShape.box(4f, 1f, 2f);
        assertThat(uvAt(box, 2f, 1f, 1f, 2)).containsExactly(4f, -1f);
        assertThat(uvAt(box, -2f, 0f, 1f, 2)).containsExactly(0f, 0f);
        int face = -1;
        for (int i = 0; i < box.faces(); i++) {
            if (!java.util.Arrays.equals(uvAt(box.withTexture(i, 1f, 0f, 0f, 1f), 2f, 1f, 1f, 2), new float[] {4f, -1f})) {
                face = i;
            }
        }
        assertThat(uvAt(box.withTexture(face, 1f, 0f, 0f, 2f), 2f, 1f, 1f, 2)).containsExactly(1f, -0.5f);
        assertThat(box.withTexture(face, 1f, 0f, 0f, 2f).withTexture(face, 0f, 0f, 0f, 1f)).isEqualTo(box);
    }

    /** Of the corner there whose normal is along the axis. */
    private static float[] uvAt(LevelShape shape, float x, float y, float z, int axis) {
        MeshData m = shape.meshes().get(0);
        for (int i = 0; i < m.vertexCount; i++) {
            if (m.positions[i * 3] == x && m.positions[i * 3 + 1] == y && m.positions[i * 3 + 2] == z
                    && Math.abs(m.normals[i * 3 + axis]) > 0.9f) {
                return new float[] {m.uvs[i * 2] + 0f, m.uvs[i * 2 + 1] + 0f};
            }
        }
        throw new AssertionError("no corner there");
    }

    @Test
    void theyStandOnTheirOriginAndRiseTowardsMinusZ() {
        for (LevelShape shape : List.of(LevelShape.box(4f, 3f, 2f), LevelShape.ramp(4f, 3f, 2f),
                LevelShape.stairs(4f, 3f, 2f, 5), LevelShape.arch(4f, 3f, 2f, 0.5f, 6),
                LevelShape.wall(4f, 3f, 2f, List.of()))) {
            BoundingBox box = shape.bounds(new BoundingBox());
            assertThat(box.min.epsilonEquals(-2f, 0f, -1f, 1e-4f)).as("%s %s", shape, box).isTrue();
            assertThat(box.max.epsilonEquals(2f, 3f, 1f, 1e-4f)).as("%s %s", shape, box).isTrue();
        }
        for (LevelShape shape : List.of(LevelShape.ramp(4f, 3f, 2f), LevelShape.stairs(4f, 3f, 2f, 5))) {
            MeshData mesh = shape.meshes().get(0);
            for (int i = 0; i < mesh.vertexCount; i++) {
                if (mesh.positions[i * 3 + 1] > 2.99f) {
                    assertThat(mesh.positions[i * 3 + 2]).isLessThan(0f);
                }
            }
        }
        assertThat(LevelShape.stairs(4f, 3f, 2f, 5).toString()).isEqualTo("stairs 4 x 3 x 2 m");
    }

    @Test
    void solidsFillWhatIsDrawn() {
        for (LevelShape shape : all().keySet()) {
            SolidParts parts = shape.solids();
            double volume = 0;
            for (int i = 0; i < parts.boxes().length; i += 6) {
                volume += 8.0 * parts.boxes()[i + 3] * parts.boxes()[i + 4] * parts.boxes()[i + 5];
            }
            if (parts.indices().length > 0) {
                float[] p = parts.vertices();
                for (int i = 0; i < parts.indices().length; i += 3) {
                    int a = parts.indices()[i] * 3;
                    int b = parts.indices()[i + 1] * 3;
                    int c = parts.indices()[i + 2] * 3;
                    volume += new Vector3(p[a], p[a + 1], p[a + 2]).dot(new Vector3(p[b], p[b + 1], p[b + 2])
                            .crs(p[c], p[c + 1], p[c + 2])) / 6.0;
                }
            }
            double drawn = all().get(shape);
            assertThat(volume).as("%s", shape).isCloseTo(drawn, within(Math.max(drawn * 2e-3, 1e-9)));
        }
    }

    @Test
    void planarCollidersLeaveTheWaysThroughFree() {
        assertThat(LevelShape.box(4f, 1f, 2f).colliders(2f)).singleElement().satisfies(c -> {
            assertThat(c.shape).isEqualTo(Collider.Shape.BOX);
            assertThat(new float[] {c.halfX, c.halfZ, c.offsetX, c.offsetZ}).containsExactly(2f, 1f, 0f, 0f);
            assertThat(c.minY).isBetween(0f, 0.01f);
            assertThat(c.maxY).isBetween(1.99f, 2f);
        });
        assertThat(LevelShape.cylinder(1.5f, 2f, 12).colliders(1f)).singleElement().satisfies(c -> {
            assertThat(c.shape).isEqualTo(Collider.Shape.CIRCLE);
            assertThat(c.radius).isEqualTo(1.5f);
        });
        List<Collider> wall = LevelShape.wall(12f, 3f, 0.2f, List.of(DOOR, WINDOW)).colliders(1f);
        assertThat(blocked(wall, -3f, 1f)).as("the door").isFalse();
        assertThat(blocked(wall, -3f, 2.5f)).as("above the door").isTrue();
        assertThat(blocked(wall, 2f, 1.5f)).as("the window").isFalse();
        assertThat(blocked(wall, 2f, 0.5f)).as("below the window").isTrue();
        assertThat(blocked(wall, 0f, 1.5f)).as("between them").isTrue();
        List<Collider> arch = LevelShape.arch(4f, 3f, 1f, 0.5f, 8).colliders(1f);
        assertThat(blocked(arch, 0f, 1.5f)).as("the way").isFalse();
        assertThat(blocked(arch, 0.1f, 2.8f)).as("the top").isTrue();
        assertThat(blocked(arch, 1.8f, 0.5f)).as("a leg").isTrue();
        List<Collider> corner = LevelShape.prism(new float[] {0, 0, 0, 4, 2, 4, 2, 2, 4, 2, 4, 0}, 1f).colliders(1f);
        assertThat(corner).as("an L is two pieces").hasSize(2).allMatch(c -> c.shape == Collider.Shape.POLYGON);
        assertThat(corner.stream().mapToDouble(c -> ShapeFaces.turning(c.points) / 2.0).sum()).isEqualTo(12.0,
                within(1e-4));
        float[] star = new float[20];
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? 3 : 1;
            star[i * 2] = (float) (-Math.sin(Math.PI * i / 5) * r);
            star[i * 2 + 1] = (float) (-Math.cos(Math.PI * i / 5) * r);
        }
        List<Collider> points = LevelShape.prism(star, 1f).colliders(1f);
        assertThat(points).hasSizeBetween(3, 7);
        assertThat(points.stream().mapToDouble(c -> ShapeFaces.turning(c.points) / 2.0).sum()).isEqualTo(
                ShapeFaces.turning(star) / 2.0, within(1e-4));
        LevelShape tent = LevelShape.mesh(new float[] {0, 0, 0, 2, 0, 0, 1, 1, 1, 1, 0.5f, 0.5f},
                new int[][] {{0, 1, 2}}, new String[] {"ember.greybox.floor"}, null);
        assertThat(tent.colliders(1f)).singleElement().satisfies(c -> assertThat(c.points).hasSize(6));
    }

    private static boolean blocked(List<Collider> all, float x, float y) {
        return all.stream().anyMatch(c -> Math.abs(x - c.offsetX) < c.halfX && y > c.minY && y < c.maxY);
    }

    @Test
    void theGreyboxMaterialsAreOneMeshAndOthersTheirOwn() {
        float[] points = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 0, 0, -1};
        int[][] faces = {{0, 1, 2, 3}, {0, 3, 4}, {0, 4, 1}};
        LevelShape mesh = LevelShape.mesh(points, faces,
                new String[] {"ember.greybox.wall", "ember.greybox.goal", "material.brick"}, new int[] {0, 1, 2});
        assertThat(mesh.materials()).containsExactly("ember.greybox.wall", "ember.greybox.goal", "material.brick");
        List<MeshData> made = mesh.meshes();
        assertThat(made).extracting(m -> m.material).containsExactly("ember.greybox", "material.brick");
        assertThat(made.get(0).vertexCount).isEqualTo(7);
        assertThat(made.get(0).colours[0]).as("the wall's").isNotEqualTo(made.get(0).colours[16]);
        assertThat(made.get(1).colours).as("a picture is not tinted").containsOnly(1f);
        assertThat(mesh.withMaterial("material.brick").meshes()).hasSize(1);
        assertThat(mesh.withMaterial("material.brick").materials()).containsExactly("material.brick");
    }

    private static final String[] FILES = {
        "{\"kind\":\"box\",\"size\":[4,1,2],\"material\":\"ember.greybox.floor\"}",
        "{\"kind\":\"ramp\",\"size\":[2,0.3,4],\"material\":\"ember.greybox.climb\"}",
        "{\"kind\":\"stairs\",\"size\":[2,3,4],\"steps\":15,\"material\":\"ember.greybox.climb\"}",
        "{\"kind\":\"cylinder\",\"radius\":0.4,\"height\":3,\"sides\":16,\"material\":\"ember.greybox.wall\"}",
        "{\"kind\":\"arch\",\"size\":[3,3,0.5],\"thickness\":0.4,\"parts\":8,\"material\":\"ember.greybox.wall\"}",
        "{\"kind\":\"prism\",\"outline\":[0,0,0,4,6,4],\"height\":0.2,\"material\":\"ember.greybox.floor\"}",
        "{\"kind\":\"wall\",\"size\":[12,3,0.2],\"material\":\"ember.greybox.wall\",\"openings\":["
            + "{\"at\":[-3,0],\"size\":[1,2.1],\"prefab\":\"prefab.door\"},{\"at\":[2,1],\"size\":[1.5,1.2]}]}",
        "{\"kind\":\"mesh\",\"points\":[0,0,0,1,0,0,1,1,0,0,1,0],\"faces\":[[0,1,2,3],[3,2,1,0]],"
            + "\"materials\":[\"ember.greybox.wall\",\"material.brick\"],\"of\":[0,1],\"uv\":{\"1\":[0.5,0,90,2]}}"};

    @Test
    void filesAreReadAndWrittenTheSame() {
        for (String file : FILES) {
            List<String> problems = new ArrayList<>();
            LevelShape shape = LevelShape.read(new JsonReader().parse(file), "m", problems);
            assertThat(problems).isEmpty();
            assertThat(shape.write().toJson(JsonWriter.OutputType.json)).isEqualTo(file);
            assertThat(LevelShape.read(shape.write(), "m", problems)).isEqualTo(shape).hasSameHashCodeAs(shape);
        }
        assertThat(LevelShape.box(4f, 1f, 2f)).isNotEqualTo(LevelShape.ramp(4f, 1f, 2f))
                .isNotEqualTo(LevelShape.box(4f, 1f, 3f)).isNotEqualTo(LevelShape.box(4f, 1f, 2f).withMaterial("m"));
    }

    /** Meshes as they were on 2026-12-26: a change here changes every game's levels. */
    @Test
    void theMeshesAreThoseOfTheGoldenFile() throws Exception {
        StringBuilder now = new StringBuilder();
        for (String file : FILES) {
            LevelShape shape = LevelShape.read(new JsonReader().parse(file), "m", new ArrayList<>());
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            int corners = 0;
            int triangles = 0;
            for (MeshData mesh : shape.meshes()) {
                corners += mesh.vertexCount;
                triangles += mesh.indexCount / 3;
                for (float[] all : new float[][] {mesh.positions, mesh.normals, mesh.uvs}) {
                    for (float v : all) {
                        int bits = Math.round(v * 1000f);
                        for (int i = 0; i < 4; i++) {
                            crc.update(bits >> i * 8);
                        }
                    }
                }
                for (int i = 0; i < mesh.indexCount; i++) {
                    crc.update(mesh.indices[i]);
                }
            }
            now.append(shape).append(": ").append(corners).append(" corners, ").append(triangles)
                    .append(" triangles, ").append(Long.toHexString(crc.getValue())).append('\n');
        }
        java.nio.file.Path golden = java.nio.file.Path.of("src/test/resources/shapes/golden.txt");
        assertThat(now.toString()).isEqualTo(java.nio.file.Files.readString(golden).replace("\r", ""));
    }

    @Test
    void mistakesInFilesAreTold() {
        told("{\"kind\":\"ball\"}", "\"kind\" must be one of arch, box, cylinder");
        told("{}", "\"kind\" must be one of");
        told("{\"kind\":\"box\"}", "\"size\" must be a list of 3 numbers");
        told("{\"kind\":\"box\",\"size\":[1,0,1]}", "height must be 0.01 to 2000 m (was 0)");
        told("{\"kind\":\"box\",\"size\":[1,1,2001]}", "depth must be");
        told("{\"kind\":\"box\",\"size\":[1,1,1],\"steps\":3}", "unknown key \"steps\" (a box has: size, material, uv)");
        told("{\"kind\":\"box\",\"size\":[1,1,1],\"uv\":{\"6\":[0,0,0,1]}}", "face 6 of 6");
        told("{\"kind\":\"stairs\",\"size\":[1,1,1],\"steps\":2.5}", "\"steps\" must be a whole number");
        told("{\"kind\":\"stairs\",\"size\":[1,1,1],\"steps\":201}", "steps must be 1 to 200");
        told("{\"kind\":\"cylinder\",\"radius\":1,\"height\":1,\"sides\":2}", "sides must be 3 to 64");
        told("{\"kind\":\"arch\",\"size\":[1,2,1],\"thickness\":0.5}", "leaves no way through");
        told("{\"kind\":\"prism\",\"outline\":[0,0,2,2,2,0,0,2],\"height\":1}", "the outline crosses itself");
        told("{\"kind\":\"prism\",\"outline\":[0,0,1,1,2,2],\"height\":1}", "the outline");
        told("{\"kind\":\"wall\",\"size\":[4,3,1],\"openings\":[{\"at\":[1.8,0],\"size\":[1,2]}]}",
                "opening 1 is not within the wall of 4 x 3 m");
        told("{\"kind\":\"wall\",\"size\":[4,3,1],\"openings\":[{\"at\":[0,0],\"size\":[1,2]},{\"at\":[0.5,1],"
                + "\"size\":[1,1]}]}", "opening 2 is less than 1 cm from opening 1");
        told("{\"kind\":\"wall\",\"size\":[4,3,1],\"openings\":[{\"at\":[0,0],\"size\":[4,3]}]}", "leave nothing");
        told("{\"kind\":\"mesh\",\"points\":[0,0,0,1,0,0,2,0,0],\"faces\":[[0,1,2]]}", "face 0 has no area");
        told("{\"kind\":\"mesh\",\"points\":[0,0,0,1,0,0,1,1,0],\"faces\":[[0,1,3]]}", "face 0 names point 3 of 3");
        told("{\"kind\":\"mesh\",\"points\":[0,0,0,1,0,0,1,1,0],\"faces\":[[0,1,2]],\"of\":[1]}",
                "face 0 has material 1 of 1");
        told("{\"kind\":\"mesh\",\"points\":[0,0],\"faces\":[[0,1,2]]}", "not three for each");
        assertThatThrownBy(() -> LevelShape.box(Float.NaN, 1f, 1f)).isInstanceOf(IllegalArgumentException.class);
    }

    private static void told(String json, String message) {
        List<String> problems = new ArrayList<>();
        LevelShape.read(new JsonReader().parse(json), "map.test, object 1", problems);
        assertThat(problems).singleElement().asString().startsWith("map.test, object 1, shape: ").contains(message);
    }
}
