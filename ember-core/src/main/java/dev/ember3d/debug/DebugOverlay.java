package dev.ember3d.debug;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;

/**
 * Lightweight diagnostics that work in any build (F-014): a metrics panel and debug shapes drawn over the world.
 * Available as {@code context.debug()}; always present, and its methods do nothing while the overlay is hidden or
 * unavailable, so game code never checks first. Toggle with F3 in dev builds.
 *
 * <p>Shapes (F3-020) are in world space (metres, Y up), live one frame and are drawn after the post effects, on top of
 * everything. The ground shapes ({@code line(x1, z1, x2, z2)}, {@code rect}, {@code circle}) lie on the plane y = 0.
 *
 * <pre>{@code
 * context.debug().rect(collider.x, collider.z, collider.width, collider.depth, Color.GREEN);
 * context.debug().box(bounds, Color.YELLOW);
 * }</pre>
 */
@PublicApi
public final class DebugOverlay {

    private static final Color PANEL_BACKGROUND = new Color(0f, 0f, 0f, 0.6f);
    private static final Color TEXT = new Color(Color.WHITE);
    private static final float PADDING = 6f;
    /** Most line segments kept per frame (F3-020); more are dropped with one warning. */
    public static final int MAX_SEGMENTS = 20_000;
    /** Segments per circle. */
    static final int CIRCLE_SEGMENTS = 24;
    private static final Color AXIS_X = new Color(1f, 0.25f, 0.25f, 1f);
    private static final Color AXIS_Y = new Color(0.3f, 1f, 0.3f, 1f);
    private static final Color AXIS_Z = new Color(0.35f, 0.55f, 1f, 1f);

    private final boolean available;
    private boolean visible;
    /** Six floats per segment: from x, y, z, to x, y, z. */
    private final FloatArray shapeData = new FloatArray(false, 6 * 64);
    private final Array<Color> shapeColors = new Array<>(false, 64);
    private boolean warnedFull;
    private final Vector3[] corners = {new Vector3(), new Vector3(), new Vector3(), new Vector3(), new Vector3(),
            new Vector3(), new Vector3(), new Vector3()};
    private final Matrix4 screen = new Matrix4();
    private final StringBuilder text = new StringBuilder(64);

    // Metrics: a one-second window, published when the window closes.
    private int windowFrames;
    private float windowSeconds;
    private float windowFrameSum;
    private float windowFrameMax;
    private double windowEngineSum;
    private double windowEngineMax;
    private long lastFixedTick = -1;
    private int fps;
    private float frameAverageMs;
    private float frameMaxMs;
    private float engineAverageMs;
    private float engineMaxMs;
    private long stepsLastFrame;
    private long droppedSteps;
    private int entities;
    private int renderCalls;
    /** Models skipped by view culling in the last frame (F3-036). */
    private int culled;
    private int passes;
    private int hidden;
    private int joined;
    private float passMs;
    /** An optional fifth line from a subsystem (lighting, F-031); empty hides it. */
    private final StringBuilder extra = new StringBuilder();

    /**
     * @param available whether the overlay can be shown (dev mode, or allowed in release by config)
     * @param visibleAtStart whether it starts visible (ignored when not available)
     */
    public DebugOverlay(boolean available, boolean visibleAtStart) {
        this.available = available;
        this.visible = available && visibleAtStart;
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isVisible() {
        return visible;
    }

    /** Shows or hides the overlay; showing does nothing when the overlay is not available. */
    public void setVisible(boolean visible) {
        boolean show = available && visible;
        if (show && !this.visible) {
            resetMetrics();
        }
        this.visible = show;
        if (!show) {
            shapeData.clear();
            shapeColors.clear();
        }
    }

    public void toggle() {
        setVisible(!visible);
    }

    /** Outlines a rectangle on the ground (y = 0) for this frame: X from x, Z from z. */
    public void rect(float x, float z, float width, float depth, Color color) {
        if (visible) {
            segment(x, 0f, z, x + width, 0f, z, color);
            segment(x + width, 0f, z, x + width, 0f, z + depth, color);
            segment(x + width, 0f, z + depth, x, 0f, z + depth, color);
            segment(x, 0f, z + depth, x, 0f, z, color);
        }
    }

    /** Draws a line on the ground (y = 0) for this frame. */
    public void line(float x1, float z1, float x2, float z2, Color color) {
        if (visible) {
            segment(x1, 0f, z1, x2, 0f, z2, color);
        }
    }

    /** Outlines a circle on the ground (y = 0) for this frame. */
    public void circle(float x, float z, float radius, Color color) {
        if (visible) {
            ring(x, 0f, z, radius, 0, color);
        }
    }

    /** Draws a line in the world for this frame. */
    public void line(float x1, float y1, float z1, float x2, float y2, float z2, Color color) {
        if (visible) {
            segment(x1, y1, z1, x2, y2, z2, color);
        }
    }

    /** Outlines an axis-aligned box in the world for this frame (12 edges). */
    public void box(BoundingBox box, Color color) {
        if (visible) {
            for (int i = 0; i < 8; i++) {
                corner(box, i, corners[i]);
            }
            edges(color);
        }
    }

    /** Outlines a box given in its own space, placed by {@code transform} (an oriented box), for this frame. */
    public void box(BoundingBox local, Matrix4 transform, Color color) {
        if (visible) {
            for (int i = 0; i < 8; i++) {
                corner(local, i, corners[i]).mul(transform);
            }
            edges(color);
        }
    }

    /** Outlines a sphere for this frame: three circles, around the X, Y and Z axes. */
    public void sphere(float x, float y, float z, float radius, Color color) {
        if (visible) {
            ring(x, y, z, radius, 0, color);
            ring(x, y, z, radius, 1, color);
            ring(x, y, z, radius, 2, color);
        }
    }

    /** Draws the world axes at a point for this frame: X red, Y green, Z blue, {@code size} metres long. */
    public void axes(float x, float y, float z, float size) {
        if (visible) {
            segment(x, y, z, x + size, y, z, AXIS_X);
            segment(x, y, z, x, y + size, z, AXIS_Y);
            segment(x, y, z, x, y, z + size, AXIS_Z);
        }
    }

    /** Draws {@code length} metres of a ray from its origin for this frame. */
    public void ray(Ray ray, float length, Color color) {
        if (visible) {
            Vector3 o = ray.origin;
            Vector3 d = ray.direction;
            segment(o.x, o.y, o.z, o.x + d.x * length, o.y + d.y * length, o.z + d.z * length, color);
        }
    }

    /** Marks a point for this frame with three short lines along the axes, {@code size} metres across. */
    public void cross(float x, float y, float z, float size, Color color) {
        if (visible) {
            float h = size * 0.5f;
            segment(x - h, y, z, x + h, y, z, color);
            segment(x, y - h, z, x, y + h, z, color);
            segment(x, y, z - h, x, y, z + h, color);
        }
    }

    /** Line segments recorded for this frame (tests, dev tools). */
    public int segmentCount() {
        return shapeColors.size;
    }

    /**
     * Engine hook, once per frame after the frame ran: feeds the metrics. Does nothing while hidden.
     *
     * @param frameSeconds real time since the previous frame
     * @param engineNanos CPU time the engine spent on this frame
     */
    /** A fifth panel line from a subsystem, such as lighting's light counts (F-031); empty hides it. */
    public void recordExtra(CharSequence line) {
        extra.setLength(0);
        if (line != null) {
            extra.append(line);
        }
    }

    /** Render passes this frame (I-700): how many, and their time in milliseconds; shown after the render calls. */
    public void recordPasses(int count, float millis) {
        passes = count;
        passMs = millis;
    }

    /** Models that walls hid from the main view, and fixed models drawn in joined meshes (F3-159); 0 is not shown. */
    public void recordScene(int hidden, int joined) {
        this.hidden = hidden;
        this.joined = joined;
    }

    public void recordFrame(float frameSeconds, long engineNanos, long fixedTick, long droppedTotal, int entityCount,
            int renderCallCount, int culledCount) {
        if (!visible) {
            return;
        }
        stepsLastFrame = lastFixedTick < 0 ? 0 : fixedTick - lastFixedTick;
        lastFixedTick = fixedTick;
        droppedSteps = droppedTotal;
        entities = entityCount;
        renderCalls = renderCallCount;
        culled = culledCount;
        windowFrames++;
        windowSeconds += frameSeconds;
        windowFrameSum += frameSeconds;
        windowFrameMax = Math.max(windowFrameMax, frameSeconds);
        windowEngineSum += engineNanos;
        windowEngineMax = Math.max(windowEngineMax, engineNanos);
        if (windowSeconds >= 1f) {
            fps = Math.round(windowFrames / windowSeconds);
            frameAverageMs = windowFrameSum / windowFrames * 1000f;
            frameMaxMs = windowFrameMax * 1000f;
            engineAverageMs = (float) (windowEngineSum / windowFrames / 1_000_000d);
            engineMaxMs = (float) (windowEngineMax / 1_000_000d);
            windowFrames = 0;
            windowSeconds = 0f;
            windowFrameSum = 0f;
            windowFrameMax = 0f;
            windowEngineSum = 0d;
            windowEngineMax = 0d;
        }
    }

    /** Engine hook: draws this frame's shapes with the world camera, then forgets them. */
    public void renderWorld(DebugCanvas canvas, Matrix4 worldProjection) {
        drawShapes(canvas, worldProjection);
        clearShapes();
    }

    /** Engine hook: forgets this frame's shapes, once every view has drawn them (F3-123). */
    public void clearShapes() {
        shapeData.clear();
        shapeColors.clear();
    }

    /** Engine hook: draws this frame's shapes, once for each view. */
    public void drawShapes(DebugCanvas canvas, Matrix4 worldProjection) {
        if (!visible || shapeColors.size == 0) {
            return;
        }
        canvas.beginLines(worldProjection);
        float[] d = shapeData.items;
        for (int i = 0; i < shapeColors.size; i++) {
            int o = i * 6;
            canvas.line(d[o], d[o + 1], d[o + 2], d[o + 3], d[o + 4], d[o + 5], shapeColors.get(i));
        }
        canvas.endLines();
    }

    /** Engine hook: draws the metrics panel in the top-left corner of the window. */
    public void renderPanel(DebugCanvas canvas, int screenWidth, int screenHeight) {
        if (!visible) {
            return;
        }
        screen.setToOrtho2D(0, 0, screenWidth, screenHeight);
        float lineHeight = canvas.lineHeight();
        int lines = extra.length() > 0 ? 5 : 4;
        float width = extra.length() > 0 ? 420f : 300f;
        float height = lines * lineHeight + 2 * PADDING;
        canvas.panel(0f, screenHeight - height, width, height, PANEL_BACKGROUND, screen);
        canvas.beginText(screen);
        float y = screenHeight - PADDING;
        canvas.text(line1(), PADDING, y, TEXT);
        canvas.text(line2(), PADDING, y - lineHeight, TEXT);
        canvas.text(line3(), PADDING, y - 2 * lineHeight, TEXT);
        canvas.text(line4(), PADDING, y - 3 * lineHeight, TEXT);
        if (extra.length() > 0) {
            canvas.text(extra, PADDING, y - 4 * lineHeight, TEXT);
        }
        canvas.endText();
    }

    /** The panel's text lines (tests and dev tools). */
    public String[] panelLines() {
        String l4 = line4().toString();
        String l3 = line3().toString();
        String l2 = line2().toString();
        String l1 = line1().toString();
        return extra.length() > 0 ? new String[] {l1, l2, l3, l4, extra.toString()} : new String[] {l1, l2, l3, l4};
    }

    private CharSequence line1() {
        text.setLength(0);
        text.append("FPS ").append(fps).append("   frame ");
        appendMs(frameAverageMs);
        text.append(" ms (max ");
        appendMs(frameMaxMs);
        return text.append(')');
    }

    private CharSequence line2() {
        text.setLength(0);
        text.append("engine ");
        appendMs(engineAverageMs);
        text.append(" ms (max ");
        appendMs(engineMaxMs);
        return text.append(')');
    }

    private CharSequence line3() {
        text.setLength(0);
        return text.append("fixed steps ").append(stepsLastFrame).append("   dropped ").append(droppedSteps);
    }

    private CharSequence line4() {
        text.setLength(0);
        text.append("entities ").append(entities).append("   render calls ").append(renderCalls);
        if (culled > 0) {
            text.append(" (culled ").append(culled).append(')');
        }
        if (hidden > 0) {
            text.append("   hidden ").append(hidden);
        }
        if (joined > 0) {
            text.append("   joined ").append(joined);
        }
        if (passes > 0) {
            text.append("   passes ").append(passes).append(" (");
            appendMs(passMs);
            text.append(" ms)");
        }
        return text;
    }

    /** Appends a millisecond value with two decimals, without String.format. */
    private void appendMs(float ms) {
        int hundredths = Math.round(ms * 100f);
        text.append(hundredths / 100).append('.');
        int fraction = hundredths % 100;
        if (fraction < 10) {
            text.append('0');
        }
        text.append(fraction);
    }

    private void segment(float x1, float y1, float z1, float x2, float y2, float z2, Color color) {
        if (shapeColors.size >= MAX_SEGMENTS) {
            if (!warnedFull) {
                warnedFull = true;
                Log.get("debug").warn("More than " + MAX_SEGMENTS + " debug line segments in one frame; the rest are "
                        + "dropped (F3-020)");
            }
            return;
        }
        shapeData.add(x1, y1, z1);
        shapeData.add(x2, y2, z2);
        shapeColors.add(color);
    }

    /** A circle of radius r around (x, y, z); axis 0: in the XZ plane, 1: in the YZ plane, 2: in the XY plane. */
    private void ring(float x, float y, float z, float r, int axis, Color color) {
        float pa = r;
        float pb = 0f;
        for (int i = 1; i <= CIRCLE_SEGMENTS; i++) {
            float angle = MathUtils.PI2 * i / CIRCLE_SEGMENTS;
            float a = r * MathUtils.cos(angle);
            float b = r * MathUtils.sin(angle);
            switch (axis) {
                case 0 -> segment(x + pa, y, z + pb, x + a, y, z + b, color);
                case 1 -> segment(x, y + pa, z + pb, x, y + a, z + b, color);
                default -> segment(x + pa, y + pb, z, x + a, y + b, z, color);
            }
            pa = a;
            pb = b;
        }
    }

    /** Corner i of a box: bit 0 picks max X, bit 1 max Y, bit 2 max Z. */
    private static Vector3 corner(BoundingBox box, int i, Vector3 out) {
        return out.set((i & 1) == 0 ? box.min.x : box.max.x, (i & 2) == 0 ? box.min.y : box.max.y,
                (i & 4) == 0 ? box.min.z : box.max.z);
    }

    /** The 12 edges between the corners: pairs that differ in one bit. */
    private void edges(Color color) {
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0) {
                    Vector3 a = corners[i];
                    Vector3 b = corners[i | bit];
                    segment(a.x, a.y, a.z, b.x, b.y, b.z, color);
                }
            }
        }
    }

    private void resetMetrics() {
        windowFrames = 0;
        windowSeconds = 0f;
        windowFrameSum = 0f;
        windowFrameMax = 0f;
        windowEngineSum = 0d;
        windowEngineMax = 0d;
        lastFixedTick = -1;
    }
}
