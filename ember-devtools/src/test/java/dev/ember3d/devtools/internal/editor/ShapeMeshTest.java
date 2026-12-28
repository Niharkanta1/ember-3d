package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.shapes.LevelShape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Editing the corners, edges and faces of a greybox shape (F3-170). */
class ShapeMeshTest {

    private static ShapeMesh of(LevelShape shape) {
        return ShapeMesh.read(shape.toMesh().write());
    }

    private static int facing(ShapeMesh mesh, float x, float y, float z) {
        for (int f = 0; f < mesh.faces.length; f++) {
            if (mesh.normal(f).nor().dst(x, y, z) < 1e-3f) {
                return f;
            }
        }
        throw new AssertionError("no such face");
    }

    /** Six times the volume within closed faces that look outward. */
    private static float volume(ShapeMesh mesh) {
        float sum = 0f;
        for (int f = 0; f < mesh.faces.length; f++) {
            int[] t = mesh.triangles(f);
            for (int i = 0; i < t.length; i += 3) {
                sum += mesh.points[t[i]].dot(new Vector3(mesh.points[t[i + 1]]).crs(mesh.points[t[i + 2]]));
            }
        }
        return sum / 6f;
    }

    /** What every mesh must be: at most two faces at an edge, every face with an area, and the game can read it. */
    private static void isWhole(ShapeMesh mesh) {
        mesh.edges().values().forEach(at -> assertThat(at.size()).isLessThanOrEqualTo(2));
        for (int f = 0; f < mesh.faces.length; f++) {
            assertThat(mesh.normal(f).len()).isGreaterThan(1e-6f);
        }
        List<String> problems = new ArrayList<>();
        assertThat(LevelShape.read(new JsonReader().parse(PrefabFiles.inline(mesh.write())), "m", problems))
                .as("%s", problems).isNotNull();
    }

    private static void isClosed(ShapeMesh mesh, float volume) {
        isWhole(mesh);
        assertThat(mesh.isOpen()).isFalse();
        assertThat(volume(mesh)).isEqualTo(volume, within(volume * 1e-3f + 1e-3f));
    }

    @Test
    void aFacePulledOutAddsItsVolume() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        ShapeMesh.Result up = box.extruded(Set.of(facing(box, 0f, 1f, 0f)), new Vector3(0f, 0.5f, 0f));
        isClosed(up.mesh(), 6f);
        assertThat(up.mesh().faces).hasNumberOfRows(10);
        assertThat(up.faces()).hasSize(1);
        assertThat(up.mesh().middle(up.corners()).y).isEqualTo(1.5f);
    }

    @Test
    void facesBesideEachOtherArePulledAsOne() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        long upright = box.edges().keySet().stream().filter(e -> box.points[ShapeMesh.first(e)].y
                != box.points[ShapeMesh.second(e)].y).findFirst().orElseThrow();
        ShapeMesh cut = box.cut(upright, 0.5f).mesh();
        isClosed(cut, 4f);
        assertThat(cut.faces).hasNumberOfRows(10);
        Set<Integer> front = new LinkedHashSet<>();
        for (int f = 0; f < cut.faces.length; f++) {
            if (cut.normal(f).nor().z > 0.9f) {
                front.add(f);
            }
        }
        assertThat(front).hasSize(2);
        ShapeMesh pulled = cut.extruded(front, new Vector3(0f, 0f, 1f)).mesh();
        isClosed(pulled, 6f);
        assertThat(pulled.faces).hasNumberOfRows(16);
    }

    @Test
    void anAlcove() {
        ShapeMesh wall = of(LevelShape.box(4f, 3f, 1f));
        ShapeMesh.Result in = wall.inset(Set.of(facing(wall, 0f, 0f, 1f)), 0.5f);
        isClosed(in.mesh(), 12f);
        ShapeMesh.Result back = in.mesh().extruded(in.faces(), new Vector3(0f, 0f, -0.5f));
        isClosed(back.mesh(), 12f - 3f * 2f * 0.5f);
        assertThatThrownBy(() -> wall.inset(Set.of(facing(wall, 0f, 0f, 1f)), 2f)).hasMessageContaining("too small");
    }

    @Test
    void whatIsDeletedCanBeFilled() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        int top = facing(box, 0f, 1f, 0f);
        Set<Integer> corners = box.cornersOf(Set.of(top));
        ShapeMesh open = box.without(Set.of(top)).mesh();
        isWhole(open);
        assertThat(open.isOpen()).isTrue();
        Set<Integer> same = new LinkedHashSet<>();
        for (int i = 0; i < open.points.length; i++) {
            if (open.points[i].y == 1f) {
                same.add(i);
            }
        }
        assertThat(same).hasSameSizeAs(corners);
        isClosed(open.filled(same).mesh(), 4f);
        assertThatThrownBy(() -> box.filled(corners)).hasMessageContaining("open edges");
    }

    @Test
    void mergedCornersMakeAWedge() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        Set<Integer> ridge = new LinkedHashSet<>();
        for (int i = 0; i < 8; i++) {
            if (box.points[i].y == 1f && box.points[i].x > 0f) {
                ridge.add(i);
            }
        }
        ShapeMesh wedge = box.merged(ridge).mesh();
        isWhole(wedge);
        assertThat(wedge.points).hasSize(7);
        assertThat(wedge.isOpen()).isFalse();
    }

    @Test
    void aMovedCornerLeavesFlatFaces() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        ShapeMesh moved = box.moved(Map.of(box.faces[facing(box, 0f, 1f, 0f)][0], new Vector3(-1f, 2f, -1f)),
                Set.of()).mesh();
        isWhole(moved);
        assertThat(moved.isOpen()).isFalse();
        assertThat(moved.faces.length).isGreaterThan(6);
    }

    @Test
    void facesAreSplitTurnedAndPainted() {
        ShapeMesh box = of(LevelShape.box(2f, 1f, 2f));
        int top = facing(box, 0f, 1f, 0f);
        assertThat(box.split(Set.of(top)).mesh().points).hasSize(12);
        assertThat(facing(box.flipped(Set.of(top)).mesh(), 0f, -1f, 0f)).isEqualTo(Math.min(top,
                facing(box, 0f, -1f, 0f)));
        ShapeMesh painted = box.painted(Set.of(top), "material.brick").mesh();
        assertThat(painted.materials).containsExactlyInAnyOrder("ember.greybox.wall", "material.brick");
        assertThat(painted.materials[painted.of[top]]).isEqualTo("material.brick");
        assertThat(painted.painted(Set.of(top), "ember.greybox.wall").mesh().materials).hasSize(1);
    }

    /** Criterion 5. */
    @Test
    void tenThousandRandomStepsLeaveNoBrokenMesh() {
        Random random = new Random(170);
        LevelShape[] kinds = {LevelShape.box(3f, 2f, 1f), LevelShape.ramp(2f, 1f, 3f), LevelShape.stairs(2f, 1f, 2f, 4),
            LevelShape.cylinder(1f, 2f, 8), LevelShape.arch(3f, 3f, 1f, 0.4f, 6),
            LevelShape.prism(new float[] {0f, 0f, 3f, 0f, 3f, 2f, 1f, 1f}, 1f),
            LevelShape.wall(5f, 3f, 0.2f, List.of(new LevelShape.Opening(0f, 0f, 1f, 2f, null)))};
        ShapeMesh mesh = null;
        Map<String, Integer> done = new HashMap<>();
        int refused = 0;
        for (int i = 0; i < 10_000; i++) {
            if (mesh == null || mesh.faces.length > 150) {
                mesh = of(kinds[random.nextInt(kinds.length)]);
            }
            String before = PrefabFiles.inline(mesh.write());
            try {
                String what = List.of("move", "extrude", "inset", "cut", "delete", "fill", "merge", "split", "flip")
                        .get(random.nextInt(9));
                ShapeMesh.Result result = step(mesh, what, random);
                assertThat(PrefabFiles.inline(mesh.write())).as("the old one has not changed").isEqualTo(before);
                isWhole(result.mesh());
                int faces = result.mesh().faces.length;
                int corners = result.mesh().points.length;
                assertThat(result.faces()).allMatch(f -> f < faces);
                assertThat(result.corners()).allMatch(c -> c < corners);
                mesh = result.mesh();
                done.merge(what, 1, Integer::sum);
            } catch (IllegalArgumentException e) {
                assertThat(e.getMessage()).isNotBlank();
                refused++;
            }
        }
        assertThat(done).as("refused %d", refused).hasSize(9);
        assertThat(done.values()).allMatch(n -> n > 50);
    }

    private static ShapeMesh.Result step(ShapeMesh mesh, String what, Random random) {
        Set<Integer> faces = new LinkedHashSet<>();
        Set<Integer> corners = new LinkedHashSet<>();
        for (int i = 0; i <= random.nextInt(3); i++) {
            faces.add(random.nextInt(mesh.faces.length));
            corners.add(random.nextInt(mesh.points.length));
        }
        return switch (what) {
            case "move" -> {
                Map<Integer, Vector3> to = new HashMap<>();
                Vector3 by = new Vector3(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f);
                corners.forEach(c -> to.put(c, new Vector3(mesh.points[c]).add(by)));
                yield mesh.moved(to, Set.of());
            }
            case "extrude" -> mesh.extruded(faces, mesh.way(faces).scl(random.nextFloat() - 0.3f));
            case "inset" -> mesh.inset(faces, random.nextFloat() * 0.3f);
            case "cut" -> {
                List<Long> edges = new ArrayList<>(mesh.edges().keySet());
                yield mesh.cut(edges.get(random.nextInt(edges.size())), random.nextFloat());
            }
            case "delete" -> mesh.without(Set.of(faces.iterator().next()));
            case "fill" -> {   // a hole, if there is one
                Set<Integer> rim = new LinkedHashSet<>();
                mesh.edges().forEach((edge, at) -> {
                    if (at.size() == 1 && rim.size() < 4) {
                        rim.add(ShapeMesh.first(edge));
                        rim.add(ShapeMesh.second(edge));
                    }
                });
                yield mesh.filled(rim);
            }
            case "merge" -> {
                int[] face = mesh.faces[faces.iterator().next()];
                yield mesh.merged(new LinkedHashSet<>(List.of(face[0], face[1])));
            }
            case "split" -> mesh.split(faces);
            default -> mesh.flipped(faces);
        };
    }

    @Test
    @Tag("timing")
    void aThousandFacesTakeFiveMilliseconds() {
        ShapeMesh large = of(LevelShape.stairs(4f, 40f, 80f, 200));
        while (large.faces.length < 1000) {
            Set<Integer> all = new LinkedHashSet<>();
            for (int f = 0; f < Math.min(150, large.faces.length); f++) {
                if (large.faces[f].length == 4) {
                    all.add(f);
                }
            }
            large = large.inset(all, 0.01f).mesh();
        }
        ShapeMesh mesh = large;
        Set<Integer> one = Set.of(facing(mesh, 0f, 1f, 0f));
        double best = Double.MAX_VALUE;
        for (int i = 0; i < 60; i++) {
            long start = System.nanoTime();
            mesh.extruded(one, new Vector3(0f, 1f, 0f));
            best = Math.min(best, (System.nanoTime() - start) / 1e6);
        }
        System.out.printf("%d faces: %.2f ms%n", mesh.faces.length, best);
        assertThat(best).isLessThan(5.0);
    }
}
