package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.debug.DebugOverlay;
import org.junit.jupiter.api.Test;

class NavMeshDrawingTest {

    @Test
    void drawsEdgesAndLinksWhileTheOverlayIsShown() {
        NavInput in = NavMeshBuilderTest.plane(8f);
        in.addLink(new Vector3(2f, 0f, 2f), new Vector3(6f, 0f, 6f), 0.5f, true, NavLinkKind.JUMP, 0);
        NavMesh mesh = NavMeshBuilderTest.build(in, 0f);
        DebugOverlay debug = new DebugOverlay(true, false);
        NavMeshDrawing.draw(mesh, debug, true, true);
        assertThat(debug.segmentCount()).as("hidden").isZero();

        debug.setVisible(true);
        NavMeshDrawing.draw(mesh, debug, true, false);
        int edges = debug.segmentCount();
        assertThat(edges).isGreaterThanOrEqualTo(4);
        NavMeshDrawing.draw(mesh, debug, false, true);
        assertThat(debug.segmentCount() - edges).as("the arc and a cross at both ends").isEqualTo(edges + 8 + 6);
    }
}
