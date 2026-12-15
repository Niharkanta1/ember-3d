package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The map widget (F3-042): projection, zoom and pan, what it draws, and no allocation, with a counting batch. */
class MinimapWidgetTest {

    final MapStyle style = MapStyle.defaults(1f);
    final WorldMapTest.Session session = new WorldMapTest.Session(null);
    final MinimapWidget widget = new MinimapWidget(session.map, new TextureRegionDrawable(new TextureRegion()), style);
    final CountingBatch batch = new CountingBatch();

    MinimapWidgetTest() {
        session.enter(0, 0, 0);
        Vector3 m = WorldMapTest.middle(session.layout(0, 0), 0);
        widget.setPlayer(m.x, m.z, 90f);
        widget.setSize(120f, 120f);
    }

    // ---- criterion 4 ----

    @Test
    void thePlayerIsInTheMiddleAndPlusZIsUp() {
        Vector3 m = WorldMapTest.middle(session.layout(0, 0), 0);
        Vector2 p = widget.toLocal(m.x, m.z, new Vector2());
        assertThat(p.x).isCloseTo(60f, within(0.001f));
        assertThat(p.y).isCloseTo(60f, within(0.001f));
        Vector2 north = widget.toLocal(m.x, m.z + 12f, new Vector2());
        assertThat(north.y - p.y).isCloseTo(120f / 9f, within(0.001f));
        assertThat(widget.getPrefWidth()).isEqualTo(120f);
    }

    @Test
    void theFullMapZoomsWithinItsRangeAndPans() {
        widget.setFull(true);
        widget.setSize(800f, 600f);
        Vector3 m = WorldMapTest.middle(session.layout(0, 0), 0);
        assertThat(widget.toLocal(m.x, m.z, new Vector2())).isEqualTo(new Vector2(400f, 300f));
        assertThat(widget.toLocal(m.x + 12f, m.z, new Vector2()).x).isCloseTo(416f, within(0.001f));

        widget.setZoom(1000f);
        assertThat(widget.zoom()).isEqualTo(48f);
        widget.setZoom(0.1f);
        assertThat(widget.zoom()).isEqualTo(6f);
        widget.pan(10f, -5f);
        assertThat(widget.toLocal(m.x, m.z, new Vector2())).isEqualTo(new Vector2(410f, 295f));

        widget.setFull(false);
        widget.pan(50f, 50f);   // the corner map follows the player
        widget.setFull(true);
        assertThat(widget.zoom()).isEqualTo(16f);
        assertThat(widget.toLocal(m.x, m.z, new Vector2())).isEqualTo(new Vector2(400f, 300f));
    }

    // ---- criteria 3 and 5 ----

    @Test
    void itDrawsTheBackgroundRoomsMarksAndThePlayer() {
        widget.draw(batch, 1f);
        assertThat(batch.drawsOf(style.background())).isPositive();
        assertThat(batch.drawsOf(style.cleared())).isEqualTo(1);    // the safe room, cleared on entry
        assertThat(batch.drawsOf(style.safe())).isEqualTo(1);
        assertThat(batch.drawsOf(style.player())).isEqualTo(2);     // dot and tick
        assertThat(batch.drawsOf(style.outline())).isPositive();    // its door neighbours, four lines each
        assertThat(batch.drawsOf(style.outline()) % 4).isZero();
        assertThat(batch.color).isEqualTo(new com.badlogic.gdx.graphics.Color(1f, 1f, 1f, 1f));   // restored
    }

    @Test
    void whatWasDrawnBeforeIsFlushedBeforeTheMapClips() {
        widget.draw(batch, 1f);
        assertThat(batch.drawsAtFirstFlush).isZero();
    }

    @Test
    void drawingAllocatesNothing() {
        widget.setFull(true);
        widget.setSize(2400f, 1080f);
        widget.setZoom(6f);
        for (int i = 0; i < 20_000; i++) {
            batch.reset();
            widget.draw(batch, 1f);
        }
        // the current-thread form: getThreadAllocatedBytes(id) can allocate a long[1] itself (24 bytes)
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long allocated = 0;
        for (int i = 0; i < 2_000; i++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            batch.reset();
            widget.draw(batch, 1f);
            if (i >= 1_000) {
                allocated += threads.getCurrentThreadAllocatedBytes() - before;
            }
        }
        assertThat(allocated).as("bytes allocated over 1,000 draws").isZero();
    }
}
