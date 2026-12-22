package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.debug.DebugOverlay;
import imgui.ImGui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** The shape, the pull and the plane of the chosen emitter in the view, with dots to drag (F3-122). */
final class EffectHandles {

    private static final Color SHAPE = new Color(0.4f, 0.8f, 1f, 1f);
    private static final Color WAY = new Color(0.5f, 1f, 0.5f, 1f);
    private static final Color PULL = new Color(1f, 0.5f, 0.9f, 1f);
    private static final Color DOT = new Color(1f, 0.6f, 0.1f, 1f);
    private static final Color TAKEN = new Color(1f, 1f, 1f, 1f);
    private static final float NEAR = 9f;

    interface Value {
        JsonValue of(float distance);
    }

    /** A dot on a line; dragged along it, it gives a field another value. */
    record Dot(String field, Vector3 from, Vector3 along, float distance, Value value) {
        Vector3 at() {
            return new Vector3(along).scl(distance).add(from);
        }
    }

    private List<Dot> dots = List.of();
    private int taken = -1;
    private int over = -1;

    boolean isHeld() {
        return taken >= 0;
    }

    /** The dots of an emitter whose effect is at a place, turned like this. */
    static List<Dot> of(JsonValue e, Vector3 place, Quaternion turned) {
        List<Dot> out = new ArrayList<>();
        Matrix4 effect = new Matrix4(place, turned, new Vector3(1f, 1f, 1f));
        float[] offset = vector(e, "offset", 0f, 0f, 0f);
        Matrix4 shape = shape(e, effect);
        Vector3 middle = shape.getTranslation(new Vector3());
        for (int i = 0; i < 3; i++) {
            int axis = i;
            Vector3 along = new Vector3(i == 0 ? 1f : 0f, i == 1 ? 1f : 0f, i == 2 ? 1f : 0f).rot(effect);
            // a little beside the middle, so that the three do not cover each other
            out.add(new Dot("offset", new Vector3(middle).mulAdd(along, 0.12f - offset[i]), along, offset[i],
                    d -> part(offset, axis, d)));
        }
        String type = word(e, "shape.type", "point");
        Vector3 x = new Vector3(Vector3.X).rot(shape);
        float radius = number(e, "shape.radius", 0.5f);
        switch (type) {
            case "ball", "halfBall", "cone", "ring" -> out.add(new Dot("shape.radius", middle, x, radius,
                    d -> positive(d)));
            case "box" -> {
                float[] size = vector(e, "shape.size", 1f, 1f, 1f);
                for (int i = 0; i < 3; i++) {
                    int axis = i;
                    out.add(new Dot("shape.size", middle, new Vector3(i == 0 ? 1f : 0f, i == 1 ? 1f : 0f,
                            i == 2 ? 1f : 0f).rot(shape), size[i] / 2f, d -> part(size, axis, Math.max(0f, d * 2f))));
                }
            }
            case "line" -> out.add(new Dot("shape.length", middle, x, number(e, "shape.length", 1f) / 2f,
                    d -> positive(d * 2f)));
            default -> { }
        }
        if (type.equals("cone")) {   // on the rim one metre up
            Vector3 up = new Vector3(Vector3.Y).rot(shape).add(middle).mulAdd(x, radius);
            out.add(new Dot("shape.angle", up, x, (float) Math.tan(Math.min(80f, number(e, "shape.angle", 25f))
                    * MathUtils.degRad), d -> EffectDocument.number(Math.max(0f, MathUtils.atan2(d, 1f)
                    * MathUtils.radDeg))));
        }
        if (EffectDocument.value(e, "pull") != null) {
            float[] to = vector(e, "pull.to", 0f, 0f, 0f);
            Vector3 there = new Vector3(to).mul(effect);
            for (int i = 0; i < 3; i++) {
                int axis = i;
                Vector3 along = new Vector3(i == 0 ? 1f : 0f, i == 1 ? 1f : 0f, i == 2 ? 1f : 0f).rot(effect);
                out.add(new Dot("pull.to", new Vector3(there).mulAdd(along, 0.12f - to[i]), along, to[i],
                        d -> part(to, axis, d)));
            }
        }
        return out;
    }

    private static Matrix4 shape(JsonValue e, Matrix4 effect) {
        float[] way = vector(e, "direction", 0f, 1f, 0f);
        Vector3 up = new Vector3(way);
        Matrix4 out = new Matrix4(effect).translate(new Vector3(vector(e, "offset", 0f, 0f, 0f)));
        return up.isZero() ? out : out.rotate(new Quaternion().setFromCross(Vector3.Y, up.nor()));
    }

    /** The pointer, once a frame. @return whether it is on a dot */
    boolean pointer(JsonValue emitter, EffectStage stage, TransformTool.View tools, ViewArea view, boolean free,
            float step, BiConsumer<String, JsonValue> change) {
        if (taken < 0) {
            dots = of(emitter, stage.at(new Vector3()), stage.turned(new Quaternion()));
        }
        float x = ImGui.getMousePosX() - view.x();
        float y = ImGui.getMousePosY() - view.y();
        if (taken >= 0 && !ImGui.isMouseDown(0)) {
            taken = -1;
        }
        if (taken < 0) {
            over = free ? under(tools, x, y) : -1;
            if (over >= 0 && ImGui.isMouseClicked(0)) {
                taken = over;
            }
            return over >= 0;
        }
        Dot dot = dots.get(taken);
        if (ImGui.getIO().getMouseDeltaX() != 0f || ImGui.getIO().getMouseDeltaY() != 0f) {
            float to = ShapeHandles.nearest(dot.from, dot.along, tools.ray(x, y));
            to = step > 0f && !dot.field.equals("shape.angle") ? Math.round(to / step) * step : to;
            change.accept(dot.field, dot.value.of(to));
        }
        return true;
    }

    private int under(TransformTool.View tools, float x, float y) {
        int best = -1;
        float least = NEAR;
        for (int i = 0; i < dots.size(); i++) {
            Vector3 at = dots.get(i).at();
            Vector2 seen = tools.onScreen(at);
            float far = seen.dst(x, y);
            if (far < least && tools.direction().dot(new Vector3(at).sub(tools.ray(x, y).origin)) > 0f) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    void shapes(JsonValue e, EffectStage stage, PerspectiveCamera camera, DebugOverlay debug) {
        Vector3 place = stage.at(new Vector3());
        Quaternion turned = stage.turned(new Quaternion());
        Matrix4 effect = new Matrix4(place, turned, new Vector3(1f, 1f, 1f));
        Matrix4 m = shape(e, effect);
        float r = number(e, "shape.radius", 0.5f);
        switch (word(e, "shape.type", "point")) {
            case "ball" -> {
                circle(debug, m, r, 0);
                circle(debug, m, r, 1);
                circle(debug, m, r, 2);
            }
            case "halfBall" -> {
                circle(debug, m, r, 1);
                arc(debug, m, r, 0);
                arc(debug, m, r, 2);
            }
            case "ring" -> {
                float half = number(e, "shape.width", 0f) / 2f;
                circle(debug, m, r + half, 1);
                if (half > 0f) {
                    circle(debug, m, Math.max(0f, r - half), 1);
                }
            }
            case "cone" -> {
                float out = (float) Math.tan(Math.min(80f, number(e, "shape.angle", 25f)) * MathUtils.degRad);
                circle(debug, m, r, 1);
                circle(debug, new Matrix4(m).translate(0f, 1f, 0f), r + out, 1);
                for (int i = 0; i < 4; i++) {
                    float c = MathUtils.cosDeg(i * 90f);
                    float s = MathUtils.sinDeg(i * 90f);
                    line(debug, m, c * r, 0f, s * r, c * (r + out), 1f, s * (r + out), SHAPE);
                }
            }
            case "box" -> {
                float[] s = vector(e, "shape.size", 1f, 1f, 1f);
                for (int i = 0; i < 4; i++) {
                    float a = i % 2 == 0 ? 0.5f : -0.5f;
                    float b = i < 2 ? 0.5f : -0.5f;
                    line(debug, m, -s[0] / 2f, a * s[1], b * s[2], s[0] / 2f, a * s[1], b * s[2], SHAPE);
                    line(debug, m, a * s[0], -s[1] / 2f, b * s[2], a * s[0], s[1] / 2f, b * s[2], SHAPE);
                    line(debug, m, a * s[0], b * s[1], -s[2] / 2f, a * s[0], b * s[1], s[2] / 2f, SHAPE);
                }
            }
            case "line" -> {
                float half = number(e, "shape.length", 1f) / 2f;
                line(debug, m, -half, 0f, 0f, half, 0f, 0f, SHAPE);
            }
            default -> { }
        }
        line(debug, m, 0f, 0f, 0f, 0f, 0.6f, 0f, WAY);
        if (EffectDocument.value(e, "pull") != null) {
            Vector3 to = new Vector3(vector(e, "pull.to", 0f, 0f, 0f)).mul(effect);
            debug.cross(to.x, to.y, to.z, 0.3f, PULL);
            float end = number(e, "pull.end", 0f);
            if (end > 0f) {
                debug.sphere(to.x, to.y, to.z, end, PULL);
            }
        }
        List<Dot> now = taken >= 0 ? dots : of(e, place, turned);
        for (int i = 0; i < now.size(); i++) {
            Vector3 at = now.get(i).at();
            debug.sphere(at.x, at.y, at.z, camera.position.dst(at) * 0.006f, i == taken || i == over ? TAKEN : DOT);
        }
    }

    private static void circle(DebugOverlay debug, Matrix4 m, float r, int axis) {
        around(debug, m, r, axis, 0f, 360f);
    }

    private static void arc(DebugOverlay debug, Matrix4 m, float r, int axis) {
        around(debug, m, r, axis, 0f, 180f);
    }

    private static void around(DebugOverlay debug, Matrix4 m, float r, int axis, float from, float to) {
        int parts = 24;
        for (int i = 0; i < parts; i++) {
            float a = from + (to - from) * i / parts;
            float b = from + (to - from) * (i + 1) / parts;
            float x0 = MathUtils.cosDeg(a) * r;
            float y0 = MathUtils.sinDeg(a) * r;
            float x1 = MathUtils.cosDeg(b) * r;
            float y1 = MathUtils.sinDeg(b) * r;
            switch (axis) {
                case 0 -> line(debug, m, 0f, y0, x0, 0f, y1, x1, SHAPE);
                case 1 -> line(debug, m, x0, 0f, y0, x1, 0f, y1, SHAPE);
                default -> line(debug, m, x0, y0, 0f, x1, y1, 0f, SHAPE);
            }
        }
    }

    private static void line(DebugOverlay debug, Matrix4 m, float x0, float y0, float z0, float x1, float y1, float z1,
            Color color) {
        Vector3 a = new Vector3(x0, y0, z0).mul(m);
        Vector3 b = new Vector3(x1, y1, z1).mul(m);
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, color);
    }

    // ---- values ----

    private static JsonValue positive(float value) {
        return EffectDocument.number(Math.max(0f, value));
    }

    private static JsonValue part(float[] vector, int axis, float value) {
        float[] out = vector.clone();
        out[axis] = value;
        return EffectDocument.numbers(out);
    }

    private static float number(JsonValue e, String path, float standard) {
        JsonValue v = EffectDocument.value(e, path);
        return v == null || !v.isNumber() ? standard : v.asFloat();
    }

    private static String word(JsonValue e, String path, String standard) {
        JsonValue v = EffectDocument.value(e, path);
        return v == null || !v.isString() ? standard : v.asString();
    }

    private static float[] vector(JsonValue e, String path, float x, float y, float z) {
        JsonValue v = EffectDocument.value(e, path);
        float[] out = {x, y, z};
        for (int i = 0; v != null && v.isArray() && v.size == 3 && i < 3; i++) {
            out[i] = v.get(i).isNumber() ? v.getFloat(i) : 0f;
        }
        return out;
    }
}
