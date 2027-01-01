package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * The see-through window (F3-081), from {@code renderer.seeThrough()}: an opening around a point of the world, usually
 * the player's chest, cut into whatever stands between it and the camera. Only materials that turn the parameter
 * {@code seeThrough} on (1) are opened, and only where they are nearer to the camera than the focus; the opening has
 * the same size on screen for near and far objects, and shadows stay whole. It is off at the start.
 *
 * <pre>{@code
 * renderer.seeThrough().setEnabled(true);                                        // Scene.enter
 * renderer.seeThrough().setFocus(player.x, player.y + 1.2f, player.z);           // every frame, after the camera
 * }</pre>
 *
 * For several players (F3-181) it opens round up to {@value #MOST} points, and each added view has one of its own:
 * {@link RenderView#seeThrough()}.
 *
 * <p>The window belongs to the renderer, not to a scene: turn it off in {@code Scene.exit} if the next scene has none.
 * Turning it on compiles a shader variant for each material that uses it, so do that before
 * {@code Materials.warmUp}.
 */
@PublicApi
public final class SeeThroughWindow {

    /** How an object shows that it is open. */
    public enum Style {
        /** A fixed screen pattern removes more pixels the more the mask is open: half see-through, no blending. */
        DITHERED,
        /** Removed where the mask is more than half open: a hard edge in the mask's shape. */
        CUT,
        /**
         * The object fades by the mask, drawn blended. Costly on phones: drawn as {@link #DITHERED} at graphics
         * levels without {@link GraphicsSettings#smoothSeeThrough}, and on glTF materials without a material asset.
         */
        SMOOTH
    }

    /** The most points it opens round. */
    public static final int MOST = 4;
    /** The engine's round mask, fading out over its outer part; the default. */
    public static final String SOFT_MASK = "ember.window-soft";
    /** The engine's mask with a ragged, leafy edge. */
    public static final String LEAFY_MASK = "ember.window-leafy";
    /** The radius at the start, as a share of the screen's height. */
    public static final float DEFAULT_RADIUS = 0.12f;

    private final BooleanSupplier smoothAllowed;
    private final Vector3[] foci = {new Vector3(), new Vector3(), new Vector3(), new Vector3()};
    private int count;
    private boolean enabled;
    private float radius = DEFAULT_RADIUS;
    private String mask = SOFT_MASK;
    private Style style = Style.DITHERED;

    /** For the renderer; games use {@code renderer.seeThrough()}. */
    public SeeThroughWindow(BooleanSupplier smoothAllowed) {
        this.smoothAllowed = Objects.requireNonNull(smoothAllowed, "smoothAllowed");
    }

    /** The point to keep in sight, in world metres; set it every frame. Nothing opens before the first call. */
    public SeeThroughWindow setFocus(float x, float y, float z) {
        foci[0].set(x, y, z);
        count = 1;
        return this;
    }

    /**
     * One of several points to keep in sight (F3-181), 0 to 3, with those before it. More than one
     * compiles other shader variants than one, the first time.
     */
    public SeeThroughWindow setFocus(int index, float x, float y, float z) {
        foci[index].set(x, y, z);
        count = Math.max(count, index + 1);
        return this;
    }

    /** Keeps only the first {@code count} points; 0 opens nothing. */
    public SeeThroughWindow setFocusCount(int count) {
        if (count < 0 || count > MOST) {
            throw new IllegalArgumentException("The window opens round 0 to " + MOST + " points, not " + count);
        }
        this.count = count;
        return this;
    }

    public int focusCount() {
        return count;
    }

    /**
     * The window's radius as a share of the screen's height.
     *
     * @throws IllegalArgumentException unless above 0 and at most 2
     */
    public SeeThroughWindow setRadius(float shareOfScreenHeight) {
        if (!(shareOfScreenHeight > 0f && shareOfScreenHeight <= 2f)) {
            throw new IllegalArgumentException("The window's radius must be above 0 and at most 2 screen heights (was "
                    + shareOfScreenHeight + ")");
        }
        radius = shareOfScreenHeight;
        return this;
    }

    /**
     * The picture laid over the window: white is open, black closed, only inside its inscribed circle. A texture asset
     * ID, {@link #SOFT_MASK} or {@link #LEAFY_MASK}. An ID that is no loaded texture is logged, and the soft mask used.
     */
    public SeeThroughWindow setMask(String textureId) {
        mask = Objects.requireNonNull(textureId, "textureId");
        return this;
    }

    /** How the opening looks; see {@link #effectiveStyle()} for what the graphics level makes of it. */
    public SeeThroughWindow setStyle(Style style) {
        this.style = Objects.requireNonNull(style, "style");
        return this;
    }

    /** Turns the window on or off. */
    public SeeThroughWindow setEnabled(boolean on) {
        enabled = on;
        return this;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Whether a focus was ever set. */
    public boolean hasFocus() {
        return count > 0;
    }

    /** Copies the first focus into {@code out} and returns it. */
    public Vector3 getFocus(Vector3 out) {
        return getFocus(0, out);
    }

    public Vector3 getFocus(int index, Vector3 out) {
        return out.set(foci[index]);
    }

    public float radius() {
        return radius;
    }

    public String mask() {
        return mask;
    }

    public Style style() {
        return style;
    }

    /**
     * The style drawn: {@link Style#SMOOTH} is {@link Style#DITHERED} at graphics levels without
     * {@link GraphicsSettings#smoothSeeThrough} (F3-083).
     */
    public Style effectiveStyle() {
        return style == Style.SMOOTH && !smoothAllowed.getAsBoolean() ? Style.DITHERED : style;
    }
}
