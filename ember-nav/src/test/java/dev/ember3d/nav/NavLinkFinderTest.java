package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.nav.internal.MeshProbe;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Jumps and drops found while a tile is built (F3-179). */
class NavLinkFinderTest {

    private static final String FOUND = "" + NavLinkRules.FOUND;

    private static NavMeshSettings settings(float tileSize) {
        NavMeshSettings settings = NavMeshBuilderTest.settings(tileSize);
        settings.links = new NavLinkRules();
        return settings;
    }

    private static NavMesh build(NavInput in, float tileSize) {
        return new NavMeshBuilder(settings(tileSize)).build(in);
    }

    private static MeshProbe probe(NavInput in, float tileSize) {
        return new MeshProbe(build(in, tileSize).detour());
    }

    /** A floor of 16 x 16 m at 0 and one beside it, from x = 16 + gap on, at another height. */
    private static NavInput two(float gap, float y) {
        NavInput in = new NavInput();
        TestLevel.box(in, 0f, -6f, 0f, 16f, 0f, 16f);
        TestLevel.box(in, 16f + gap, -6f, 0f, 32f + gap, y, 16f);
        return in;
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f, 16f, 32f})
    void dropsGoDownOnly(float tileSize) {
        MeshProbe probe = probe(two(0f, -2f), tileSize);
        assertThat(probe.links()).contains("1>" + FOUND).doesNotContain("=");
        assertThat(probe.reaches(8f, 0f, 8f, 24f, -2f, 8f)).isTrue();
        assertThat(probe.reaches(24f, -2f, 8f, 8f, 0f, 8f)).isFalse();
        assertThat(probe.joined()).hasSizeBetween(4, 12).allSatisfy(l -> {
            assertThat(l[0]).as("its start").isBetween(14.8f, 15.7f);
            assertThat(l[3]).as("its end").isBetween(16.3f, 17.6f);
        });
        assertThat(probe(two(0f, -4f), tileSize).links()).as("too deep").isEmpty();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 8f, 16f, 32f})
    void gapsAreJumpedBothWays(float tileSize) {
        for (float y : new float[] {0f, 0.6f, -0.6f}) {
            MeshProbe probe = probe(two(2f, y), tileSize);
            assertThat(probe.links()).as("%s", y).contains("0=" + FOUND).doesNotContain(">");
            assertThat(probe.reaches(8f, 0f, 8f, 26f, y, 8f)).as("%s", y).isTrue();
            assertThat(probe.reaches(26f, y, 8f, 8f, 0f, 8f)).as("%s", y).isTrue();
        }
        assertThat(probe(two(3.4f, 0f), tileSize).links()).as("too wide").isEmpty();
        MeshProbe down = probe(two(2f, -1.4f), tileSize);
        assertThat(down.reaches(8f, 0f, 8f, 26f, -1.4f, 8f)).isTrue();
        assertThat(down.reaches(26f, -1.4f, 8f, 8f, 0f, 8f)).as("too high").isFalse();
    }

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f})
    void aRailingOrAWallStopsThem(float tileSize) {
        for (float high : new float[] {0.8f, 3f}) {
            NavInput drop = two(0f, -2f);
            drop.addTriangles(new float[] {15.9f, 0f, 0f, 15.9f, 0f, 16f, 15.9f, high, 16f, 15.9f, high, 0f}, 4,
                    new int[] {0, 1, 2, 0, 2, 3}, 6, NavAreas.NONE);
            assertThat(probe(drop, tileSize).links()).as("%s m", high).isEmpty();
            NavInput jump = two(1.5f, 0f);
            TestLevel.box(jump, 16.6f, -6f, 0f, 16.8f, high, 16f);
            assertThat(probe(jump, tileSize).links()).as("%s m", high).isEmpty();
        }
        // An opening of 2 m in the railing: only through there.
        NavInput open = two(0f, -2f);
        TestLevel.box(open, 15.8f, 0f, 0f, 16f, 0.8f, 7f);
        TestLevel.box(open, 15.8f, 0f, 9f, 16f, 0.8f, 16f);
        assertThat(probe(open, tileSize).joined()).isNotEmpty().allSatisfy(l ->
                assertThat(l[2]).isBetween(7.2f, 8.8f));
    }

    @Test
    void aDropDoesNotLeadOverADitch() {
        NavInput in = new NavInput();
        TestLevel.box(in, 0f, -6f, 0f, 16f, 0f, 16f);
        TestLevel.box(in, 16f, -6f, 0f, 16.8f, -3.5f, 16f);   // nobody gets out of there
        TestLevel.box(in, 16.8f, -6f, 0f, 32f, -2f, 16f);
        assertThat(probe(in, 0f).links()).isEmpty();
    }

    @Test
    void aLowCeilingStopsThem() {
        NavInput in = two(1.5f, 0f);
        TestLevel.box(in, 16f, 1.2f, 0f, 17.5f, 1.6f, 16f);
        assertThat(probe(in, 0f).links()).isEmpty();
        NavInput high = two(1.5f, 0f);
        TestLevel.box(high, 16f, 3.4f, 0f, 17.5f, 3.8f, 16f);
        assertThat(probe(high, 0f).links()).isNotEmpty();
    }

    @Test
    void aClosedVolumeStopsThemAsAPropDoes() {
        NavInput in = two(1.5f, 0f);
        in.markPrism(new float[] {16.2f, -1f, 17.3f, -1f, 17.3f, 17f, 16.2f, 17f}, -1f, 1f, NavAreas.NONE);
        assertThat(probe(in, 16f).links()).isEmpty();
    }

    @Test
    void whatAShortWalkReachesIsNotLinked() {
        assertThat(probe(NavMeshBuilderTest.plane(32f), 16f).links()).as("open ground").isEmpty();
        NavInput hole = new NavInput();
        TestLevel.floor(hole, 0f, 0f, 0f, 7f, 16f);
        TestLevel.floor(hole, 8f, 0f, 0f, 16f, 16f);
        TestLevel.floor(hole, 7f, 0f, 0f, 8f, 7f);
        TestLevel.floor(hole, 7f, 0f, 8f, 8f, 16f);
        assertThat(probe(hole, 0f).links()).as("round a hole of 1 m").isEmpty();
    }

    @Test
    void theLevelsOwnLinksWin() {
        NavInput in = two(0f, -2f);
        in.addLink(new Vector3(15.2f, 0f, 8f), new Vector3(17f, -2f, 8f), 0.6f, false, NavLinkKind.CUSTOM, 7);
        MeshProbe probe = probe(in, 0f);
        assertThat(probe.links()).contains(">7").contains(FOUND);
        assertThat(probe.joined().stream().filter(l -> Math.abs(l[2] - 8f) < 1.2f)).hasSize(1);
    }

    @Test
    void theyAreApart() {
        List<float[]> links = probe(TestLevel.build(), 0f).joined();
        assertThat(links).hasSizeGreaterThan(5);
        for (int i = 0; i < links.size(); i++) {
            for (int k = 0; k < i; k++) {
                float[] a = links.get(i);
                float[] b = links.get(k);
                assertThat(Math.max(Vector3.dst(a[0], a[1], a[2], b[0], b[1], b[2]),
                        Vector3.dst(a[3], a[4], a[5], b[3], b[4], b[5]))).isGreaterThan(1.5f);
            }
        }
    }

    @Test
    void ofTooManyTheShortestStay() {
        NavInput in = new NavInput();
        for (int z = 0; z < 24; z++) {   // islands with gaps of 1 m in one direction and 2 m in the other
            for (int x = 0; x < 24; x++) {
                TestLevel.floor(in, x * 5f, 0f, z * 6f, x * 5f + 4f, z * 6f + 4f);
            }
        }
        MeshProbe probe = probe(in, 0f);
        assertThat(probe.links().split(" ")).hasSize(256);
        assertThat(probe.joined()).allSatisfy(l -> assertThat(Math.abs(l[5] - l[2])).as("along X").isLessThan(0.5f));
    }

    @Test
    void withoutRulesNothingChanges() {
        NavMeshSettings settings = NavMeshBuilderTest.settings(16f);
        assertThat(settings.hash()).as("baked meshes stay valid").isEqualTo(HASH_OF_TILES_OF_16);
        NavMeshSettings with = settings(16f);
        assertThat(with.hash()).isNotEqualTo(settings.hash());
        assertThat(with.copy().hash()).isEqualTo(with.hash());
        NavMesh plain = new NavMeshBuilder(settings).build(TestLevel.build());
        NavMesh linked = new NavMeshBuilder(with).build(TestLevel.build());
        MeshProbe a = new MeshProbe(plain.detour());
        MeshProbe b = new MeshProbe(linked.detour());
        int differ = 0;
        for (float z = TestLevel.MIN; z < TestLevel.MAX; z += 0.5f) {
            for (float x = TestLevel.MIN; x < TestLevel.MAX; x += 0.5f) {
                differ += a.on(x, 0f, z) == b.on(x, 0f, z) ? 0 : 1;
            }
        }
        assertThat(differ).as("the same ground with links, but for rounding, of 9216 points").isLessThan(20);
        byte[] bytes = NavMeshBytes.write(linked);
        assertThat(new MeshProbe(NavMeshBytes.read(bytes, with).detour()).links())
                .as("saved with their tiles").isEqualTo(new MeshProbe(linked.detour()).links()).contains(FOUND);
    }

    /** What F3-095's code gave. */
    private static final long HASH_OF_TILES_OF_16 = 2699063053155754312L;

    @Test
    void rulesAreReadAndChecked() {
        assertThat(NavMeshSettings.read(new JsonReader().parse("{\"links\": true}")).links.maxDrop).isEqualTo(3f);
        assertThat(NavMeshSettings.read(new JsonReader().parse("{\"links\": false}")).links).isNull();
        NavMeshSettings read = NavMeshSettings.read(new JsonReader().parse(
                "{\"links\": {\"maxDrop\": 5, \"maxRise\": 1}}"));
        assertThat(read.links.maxDrop).isEqualTo(5f);
        assertThat(read.links.maxRise).isEqualTo(1f);
        assertThat(read.links.maxJump).isEqualTo(2.5f);
        assertThatThrownBy(() -> NavMeshSettings.read(new JsonReader().parse("{\"links\": {\"far\": 5}}")))
                .hasMessageContaining("links.far");
        NavMeshSettings wrong = settings(16f);
        wrong.links.maxDrop = 0.2f;
        assertThatThrownBy(() -> new NavMeshBuilder(wrong)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("that is a step, not a drop");
    }
}
