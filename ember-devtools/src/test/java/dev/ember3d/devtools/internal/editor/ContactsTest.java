package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.GdxNativesLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where boxes meet the triangles of a scene (F3-169). */
class ContactsTest {

    private static final Quaternion STRAIGHT = new Quaternion();

    @BeforeAll
    static void natives() {
        GdxNativesLoader.load();
    }

    /** A solid box of the scene: its middle and its size. */
    static Contacts.Solid box(int entity, float x, float y, float z, float w, float h, float d, Quaternion turn) {
        BoundingBox unit = new BoundingBox(new Vector3(-0.5f, -0.5f, -0.5f), new Vector3(0.5f, 0.5f, 0.5f));
        TriangleTree tree = TriangleTree.of(unit);
        return new Contacts.Solid(entity, () -> tree, unit,
                new Matrix4(new Vector3(x, y, z), turn, new Vector3(w, h, d)));
    }

    static SolidShape shape(float w, float h, float d, Quaternion turn) {
        BoundingBox unit = new BoundingBox(new Vector3(-0.5f, -0.5f, -0.5f), new Vector3(0.5f, 0.5f, 0.5f));
        return new SolidShape(List.of(SolidShape.Box.of(unit, new Matrix4(new Vector3(), turn, new Vector3(w, h, d)),
                Vector3.Zero)));
    }

    private static Contacts wall() {
        return new Contacts(List.of(box(1, 5.5f, 0f, 0f, 1f, 10f, 10f, STRAIGHT)));
    }

    @Test
    void aBoxStopsAtAFace() {
        Contacts.Touch touch = wall().sweep(shape(1f, 1f, 1f, STRAIGHT), new Vector3(), new Vector3(10f, 0f, 0f));
        assertThat(touch.share() * 10f).isCloseTo(4.5f, within(1e-5f));
        assertThat(touch.normal().epsilonEquals(-1f, 0f, 0f, 1e-5f)).isTrue();
        assertThat(touch.entity()).isEqualTo(1);
        assertThat(wall().sweep(shape(1f, 1f, 1f, STRAIGHT), new Vector3(), new Vector3(4.4f, 0f, 0f))).isNull();
        assertThat(wall().sweep(shape(1f, 1f, 1f, STRAIGHT), new Vector3(), new Vector3(-10f, 0f, 0f))).isNull();
    }

    @Test
    void aTurnedBoxStopsWithItsEdgeAndAnEdgeAtAnEdge() {
        SolidShape turned = shape(1f, 1f, 1f, new Quaternion(Vector3.Y, 45f));
        assertThat(wall().sweep(turned, new Vector3(), new Vector3(10f, 0f, 0f)).share() * 10f)
                .isCloseTo(5f - (float) Math.sqrt(0.5), within(1e-5f));
        // A post leaning over a beam: only the edges of both meet.
        Contacts beam = new Contacts(List.of(box(1, 5f, 0f, 0f, 1f, 1f, 10f, new Quaternion(Vector3.Z, 45f))));
        SolidShape post = shape(1f, 10f, 1f, new Quaternion(Vector3.Y, 45f));
        assertThat(beam.sweep(post, new Vector3(), new Vector3(10f, 0f, 0f)).share() * 10f)
                .isCloseTo(5f - 2f * (float) Math.sqrt(0.5), within(1e-4f));
    }

    @Test
    void aLongPullDoesNotGoThroughAThinWall() {
        Contacts thin = new Contacts(List.of(box(1, 50f, 0f, 0f, 0.01f, 10f, 10f, STRAIGHT)));
        assertThat(thin.sweep(shape(0.2f, 0.2f, 0.2f, STRAIGHT), new Vector3(), new Vector3(100f, 0f, 0f)).share()
                * 100f).isCloseTo(49.895f, within(1e-3f));
    }

    @Test
    void whatTouchesSlidesAndWhatStandsInSomethingCanLeave() {
        SolidShape crate = shape(1f, 1f, 1f, STRAIGHT);
        Vector3 touching = new Vector3(4.5f, 0f, 0f);
        assertThat(wall().overlaps(crate, touching, Contacts.SKIN)).isFalse();
        assertThat(wall().sweep(crate, touching, new Vector3(0f, 0f, 3f))).isNull();
        assertThat(wall().sweep(crate, touching, new Vector3(1f, 0f, 0f)).share()).isZero();
        Vector3 in = new Vector3(4.8f, 0f, 0f);
        assertThat(wall().overlaps(crate, in, Contacts.SKIN)).isTrue();
        assertThat(wall().sweep(crate, in, new Vector3(-2f, 0f, 0f))).isNull();
    }

    @Test
    void aSmallThingInTheMiddleOfAThickOneIsInIt() {
        SolidShape small = shape(0.1f, 0.1f, 0.1f, STRAIGHT);
        assertThat(wall().overlaps(small, new Vector3(5.5f, 0f, 0f), 0.01f)).isTrue();
        assertThat(wall().overlaps(small, new Vector3(4f, 0f, 0f), 0.01f)).isFalse();
        assertThat(wall().free(small, new Vector3(5.3f, 0f, 0f), 1f, null).epsilonEquals(-0.35f, 0f, 0f, 1e-4f))
                .isTrue();
    }

    @Test
    void outOfACornerGoesTwoWays() {
        Contacts corner = new Contacts(List.of(box(1, 5.5f, 0f, 0f, 1f, 10f, 20f, STRAIGHT),
                box(2, 0f, 0f, 5.5f, 20f, 10f, 1f, STRAIGHT)));
        Vector3 out = corner.free(shape(1f, 1f, 1f, STRAIGHT), new Vector3(4.8f, 0f, 4.7f), 1f, null);
        assertThat(out.epsilonEquals(-0.3f, 0f, -0.2f, 1e-4f)).as(out.toString()).isTrue();
        assertThat(corner.free(shape(1f, 1f, 1f, STRAIGHT), new Vector3(4.8f, 0f, 4.7f), 0.2f, null)).isNull();
    }

    /** Against a slow calculation: very many small steps, each by whether a point of one is in the other. */
    @Test
    void thousandRandomCasesAgreeWithSmallSteps() {
        Random random = new Random(169);
        int met = 0;
        for (int i = 0; i < 1000; i++) {
            Quaternion a = new Quaternion().setEulerAngles(random.nextInt(360), random.nextInt(360), random.nextInt(9));
            Quaternion b = new Quaternion().setEulerAngles(random.nextInt(360), random.nextInt(360), random.nextInt(9));
            Contacts contacts = new Contacts(List.of(box(1, random.nextFloat() * 2f - 1f, random.nextFloat() * 2f - 1f,
                    4f, 0.3f + random.nextFloat() * 2f, 0.3f + random.nextFloat() * 2f, 0.3f + random.nextFloat(), a)));
            SolidShape shape = shape(0.3f + random.nextFloat(), 0.3f + random.nextFloat(), 0.3f + random.nextFloat(), b);
            Vector3 way = new Vector3(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, 8f);
            Contacts.Touch touch = contacts.sweep(shape, new Vector3(), way);
            float first = 2f;
            for (float t = 0f; t <= 1f; t += 0.002f) {
                if (contacts.overlaps(shape, new Vector3(way).scl(t), Contacts.SKIN)) {
                    first = t;
                    break;
                }
            }
            if (first <= 1f) {
                met++;
                assertThat(touch).as("case " + i).isNotNull();
                assertThat(touch.share()).as("case " + i).isLessThanOrEqualTo(first + 1e-3f)
                        .isGreaterThan(first - 0.03f);
            } else if (touch != null) {   // only grazes it
                assertThat(contacts.overlaps(shape, new Vector3(way).scl(touch.share()), 0.05f)).isFalse();
            }
            if (touch != null) {
                assertThat(contacts.overlaps(shape, new Vector3(way).scl(touch.share()), Contacts.SKIN)).isFalse();
            }
        }
        assertThat(met).isGreaterThan(300);
    }

    /** The overlap that the test above leans on, by points of one box looked for in the other. */
    @Test
    void overlapsAgreeWithPoints() {
        Random random = new Random(7);
        for (int i = 0; i < 1000; i++) {
            Quaternion a = new Quaternion().setEulerAngles(random.nextInt(360), random.nextInt(360), random.nextInt(9));
            Quaternion b = new Quaternion().setEulerAngles(random.nextInt(360), random.nextInt(360), random.nextInt(9));
            Contacts.Solid solid = box(1, random.nextFloat() * 2f, random.nextFloat() * 2f, 0f, 1f, 1.5f, 0.7f, a);
            SolidShape shape = shape(1.2f, 0.4f, 0.8f, b);
            SolidShape.Box box = shape.boxes().get(0);
            boolean common = false;
            for (float x = -0.95f; x < 1f && !common; x += 0.19f) {
                for (float y = -0.95f; y < 1f && !common; y += 0.19f) {
                    for (float z = -0.95f; z < 1f && !common; z += 0.19f) {
                        common = solid.box().contains(new Vector3().mulAdd(box.x(), x * box.half().x)
                                .mulAdd(box.y(), y * box.half().y).mulAdd(box.z(), z * box.half().z).mul(solid.back()));
                    }
                }
            }
            boolean overlaps = new Contacts(List.of(solid)).overlaps(shape, new Vector3(), 0.0001f);
            if (common) {
                assertThat(overlaps).as("case " + i).isTrue();
            } else {   // the points are coarse: what they do not see must be shallow
                assertThat(new Contacts(List.of(solid)).overlaps(shape, new Vector3(), 0.12f)).as("case " + i).isFalse();
            }
        }
    }

    @Test
    void theTreeFindsWhatALookAtAllFinds() {
        Random random = new Random(3);
        int n = 3000;
        float[] v = new float[n * 9];
        int[] indices = new int[n * 3];
        for (int t = 0; t < n; t++) {
            float x = random.nextFloat() * 50f;
            float y = random.nextFloat() * 5f;
            float z = random.nextFloat() * 50f;
            for (int c = 0; c < 3; c++) {
                v[t * 9 + c * 3] = x + random.nextFloat();
                v[t * 9 + c * 3 + 1] = y + random.nextFloat();
                v[t * 9 + c * 3 + 2] = z + random.nextFloat();
                indices[t * 3 + c] = t * 3 + c;
            }
        }
        TriangleTree tree = new TriangleTree(v, indices);
        for (int i = 0; i < 200; i++) {
            Vector3 min = new Vector3(random.nextFloat() * 45f, random.nextFloat() * 4f, random.nextFloat() * 45f);
            Vector3 max = new Vector3(min).add(3f);
            com.badlogic.gdx.utils.IntArray found = new com.badlogic.gdx.utils.IntArray();
            tree.near(min, max, found);
            List<Integer> all = new ArrayList<>();
            for (int t = 0; t < n; t++) {
                boolean meets = true;
                for (int a = 0; a < 3; a++) {
                    float p = v[t * 9 + a];
                    float q = v[t * 9 + 3 + a];
                    float r = v[t * 9 + 6 + a];
                    float low = a == 0 ? min.x : a == 1 ? min.y : min.z;
                    meets &= Math.min(p, Math.min(q, r)) <= low + 3f && Math.max(p, Math.max(q, r)) >= low;
                }
                if (meets) {
                    all.add(t);
                }
            }
            found.sort();
            assertThat(found.toArray()).containsExactly(all.stream().mapToInt(Integer::intValue).toArray());
        }
    }
}
