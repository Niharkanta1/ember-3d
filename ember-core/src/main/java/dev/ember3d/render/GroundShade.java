package dev.ember3d.render;

import dev.ember3d.core.PublicApi;
import java.nio.ByteBuffer;

/**
 * Darkens the world by a grid seen from above (F3-147): one byte a cell, 0 black and 255 as it is, eased over time and
 * smoothed between cells. Everything that stands in a dark cell is dark. Off until {@link #set} is called, and off
 * again when the scene's world changes; shaders pay for it only while it is on.
 *
 * <pre>{@code
 * GroundShade shade = context.renderer().groundShade();
 * shade.set(0f, 0f, 128, 128, 1f);
 * shade.cells().put(cellZ * 128 + cellX, (byte) 90);
 * shade.changed();
 * }</pre>
 */
@PublicApi
public interface GroundShade {

    /**
     * Turns it on for a grid of {@code width} by {@code depth} cells of {@code cell} metres whose corner is at (x, z);
     * all of it is as bright as before. Beyond the edge the cells of the edge count.
     *
     * @throws IllegalArgumentException if a size is not positive or more than 1024 cells
     */
    void set(float x, float z, int width, int depth, float cell);

    /** The cells, row by row along X; write into it and call {@link #changed}. */
    ByteBuffer cells();

    /** The cells were written: the picture eases towards them. */
    void changed();

    /** Seconds from black to full brightness; 0 for at once. 0.6 at start. */
    void setFadeSeconds(float seconds);

    /** Shows the cells as they are now, without easing: after loading. */
    void finish();

    /** Turns it off. */
    void clear();

    boolean active();
}
