package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.nav.internal.MeshProbe;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Saved meshes (F3-095, criterion 3). */
class NavMeshBytesTest {

    @ParameterizedTest
    @ValueSource(floats = {0f, 16f})
    void aMeshReadBackIsTheSame(float tileSize) {
        NavInput level = TestLevel.build();
        level.markBox(new BoundingBox(new Vector3(20f, -1f, 0f), new Vector3(28f, 1f, 8f)), NavAreas.WATER);
        level.addLink(new Vector3(1f, 3f, -8f), new Vector3(3.5f, 0f, -8f), 0.5f, false, NavLinkKind.DROP, 7);
        NavMesh mesh = NavMeshBuilderTest.build(level, tileSize);
        byte[] bytes = NavMeshBytes.write(mesh);
        NavMesh read = NavMeshBytes.read(bytes, NavMeshBuilderTest.settings(tileSize));

        assertThat(NavMeshBytes.write(read)).isEqualTo(bytes);
        assertThat(read.polygonCount()).isEqualTo(mesh.polygonCount());
        assertThat(read.tileCount()).isEqualTo(mesh.tileCount());
        assertThat(read.bounds(new BoundingBox()).min).isEqualTo(mesh.bounds(new BoundingBox()).min);
        MeshProbe probe = new MeshProbe(read.detour());
        assertThat(probe.areaAt(24f, 0f, 4f)).isEqualTo(NavAreas.WATER);
        assertThat(probe.links()).isEqualTo("1>7");
        assertThat(probe.reaches(-1f, 3f, -8f, 24f, 0f, 24f)).isTrue();
    }

    @Test
    void anEmptyMeshIsSavedToo() {
        for (float tileSize : new float[] {0f, 16f}) {
            byte[] bytes = NavMeshBytes.write(NavMeshBuilderTest.build(new NavInput(), tileSize));
            NavMesh read = NavMeshBytes.read(bytes, NavMeshBuilderTest.settings(tileSize));
            assertThat(read.polygonCount()).isZero();
            assertThat(read.bounds(new BoundingBox()).isValid()).isFalse();
        }
    }

    @Test
    void otherSettingsAndDamageAreRefused() {
        byte[] bytes = NavMeshBytes.write(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(8f), 0f));
        NavMeshSettings other = NavMeshBuilderTest.settings(0f);
        long hash = other.hash();
        other.agentRadius = 0.5f;
        refused(bytes, other, Long.toHexString(hash));
        refused(bytes, other, Long.toHexString(other.hash()));

        NavMeshSettings same = NavMeshBuilderTest.settings(0f);
        refused(Arrays.copyOf(bytes, 10), same, "10 bytes");
        refused(Arrays.copyOf(bytes, bytes.length - 40), same, "damaged");
        byte[] changed = bytes.clone();
        changed[bytes.length / 2] ^= 1;
        refused(changed, same, "damaged");
        changed = bytes.clone();
        changed[0] = 0;
        refused(changed, same, "E3NM");
        changed = bytes.clone();
        changed[4] = 9;
        refused(changed, same, "format 9");
    }

    private static void refused(byte[] bytes, NavMeshSettings settings, String why) {
        assertThatThrownBy(() -> NavMeshBytes.read(bytes, settings)).isInstanceOf(NavMeshFormatException.class)
                .hasMessageContaining(why);
    }
}
