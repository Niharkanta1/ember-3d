package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Draws its entity's {@link Model} a second time as a cartoon outline (F3-015): an inverted hull, front faces culled
 * and pushed out along normals averaged per position, so hard edges do not split the line. A component: add it next
 * to a {@code Model}. Costs one extra draw per model part and, once per mesh, a copy of the mesh with averaged
 * normals. In prefab JSON: {@code "Outline": { "color": "#000000", "width": 3 }}.
 *
 * <p>For inner edges that hulls miss, add the post effect {@code ember.edges} (F3-014).
 */
@PublicApi
public final class Outline {

    /** Line colour, linear 0-1; alpha is ignored (outlines are opaque). */
    public final Color color = new Color(0x1a1420ff);
    /**
     * Line width in pixels of a 1080-pixel-high screen, scaled with the window height so it looks the same on every
     * screen; 0 hides the outline.
     */
    @FieldHelp(min = 0f, max = 20f)
    public float width = 2f;
}
