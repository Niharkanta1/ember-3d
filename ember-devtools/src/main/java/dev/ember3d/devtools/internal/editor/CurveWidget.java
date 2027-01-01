package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.CurveMath.Point;
import dev.ember3d.devtools.internal.editor.CurveMath.Stop;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiCol;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Curves and gradients whose points are moved with the mouse (F3-122): drag a point, double-click for a new one, right
 * click for its menu with ready shapes, copy and paste. Values are the lists that effect files have.
 */
final class CurveWidget {

    private static final float NEAR = 9f;
    private static final float HEIGHT = 90f;

    private String held;       // the widget whose point the mouse has
    private int point;
    private String chosen;     // the gradient whose colour is shown
    private int stop;
    private float top;         // of the curve that is held, which must not grow under the mouse
    private int asked = -1;    // the point a menu is for

    /**
     * Draws a curve.
     *
     * @param least value that it may have
     * @param most the top that is always shown
     * @return the new list, or null when nothing was changed
     */
    JsonValue curve(String id, JsonValue value, float least, float most) {
        List<Point> points = CurveMath.curve(value);
        List<Point> now = null;
        float width = Math.max(60f, ImGui.calcItemWidth());
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        boolean mine = id.equals(held);
        float high = mine ? top : Math.max(most, CurveMath.highest(points) * 1.05f);
        float low = Math.min(0f, CurveMath.lowest(points) * 1.05f);
        ImGui.invisibleButton("##curve" + id, width, HEIGHT, ImGuiButtonFlags.MouseButtonLeft
                | ImGuiButtonFlags.MouseButtonRight);
        boolean over = ImGui.isItemHovered();
        float mx = ImGui.getMousePosX();
        float my = ImGui.getMousePosY();
        float time = (mx - x0) / width;
        float at = high - (my - y0) / HEIGHT * (high - low);
        int near = -1;
        float best = NEAR * NEAR;
        for (int i = 0; i < points.size(); i++) {
            float dx = x0 + points.get(i).time() * width - mx;
            float dy = y0 + (high - points.get(i).value()) / (high - low) * HEIGHT - my;
            if (dx * dx + dy * dy < best) {
                best = dx * dx + dy * dy;
                near = i;
            }
        }
        if (over && ImGui.isMouseDoubleClicked(0) && near < 0) {
            now = CurveMath.add(points, time, at, least);
        } else if (ImGui.isItemActivated() && ImGui.isMouseDown(0) && near >= 0) {
            held = id;
            point = near;
            top = high;
        } else if (mine && ImGui.isItemActive() && point < points.size()) {
            if (ImGui.getIO().getMouseDeltaX() != 0f || ImGui.getIO().getMouseDeltaY() != 0f) {
                now = CurveMath.move(points, point, time, at, least);
            }
        } else if (mine && !ImGui.isMouseDown(0)) {
            held = null;
        }
        if (over && ImGui.isMouseClicked(1)) {
            asked = near;
            ImGui.openPopup("curveMenu" + id);
        }
        draw(points, mine ? point : over ? near : -1, x0, y0, width, high, low);
        if (over && near >= 0 || mine) {
            Point p = points.get(Math.min(points.size() - 1, mine ? point : near));
            ImGui.setTooltip(String.format(Locale.ROOT, "%.2f at %.0f %%", p.value(), p.time() * 100f));
        } else if (over) {
            ImGui.setItemTooltip("Drag points; double-click adds one; right click for more");
        }
        List<Point> chosenShape = menu(id, points);
        now = chosenShape == null ? now : chosenShape;
        return now == null ? null : CurveMath.json(now);
    }

    private void draw(List<Point> points, int lit, float x0, float y0, float width, float high, float low) {
        ImDrawList list = ImGui.getWindowDrawList();
        list.addRectFilled(x0, y0, x0 + width, y0 + HEIGHT, ImGui.getColorU32(ImGuiCol.FrameBg), 3f);
        for (int i = 1; i < 4; i++) {
            list.addLine(x0 + width * i / 4f, y0, x0 + width * i / 4f, y0 + HEIGHT, ImGui.getColorU32(ImGuiCol.Border));
        }
        float zero = y0 + high / (high - low) * HEIGHT;
        list.addLine(x0, zero, x0 + width, zero, ImGui.getColorU32(ImGuiCol.TextDisabled));
        int line = ImGui.getColorU32(ImGuiCol.PlotLines);
        float lastX = x0;
        float lastY = y0 + (high - points.get(0).value()) / (high - low) * HEIGHT;
        for (Point p : points) {
            float x = x0 + p.time() * width;
            float y = y0 + (high - p.value()) / (high - low) * HEIGHT;
            list.addLine(lastX, lastY, x, y, line, 1.5f);
            lastX = x;
            lastY = y;
        }
        list.addLine(lastX, lastY, x0 + width, lastY, line, 1.5f);
        for (int i = 0; i < points.size(); i++) {
            float x = x0 + points.get(i).time() * width;
            float y = y0 + (high - points.get(i).value()) / (high - low) * HEIGHT;
            list.addCircleFilled(x, y, i == lit ? 5f : 3.5f, i == lit ? 0xffffffff : line);
        }
        list.addText(x0 + 4f, y0 + 2f, ImGui.getColorU32(ImGuiCol.TextDisabled), String.format(Locale.ROOT, "%.4g", high));
    }

    private List<Point> menu(String id, List<Point> points) {
        List<Point> out = null;
        if (!ImGui.beginPopup("curveMenu" + id)) {
            return null;
        }
        if (asked >= 0 && asked < points.size() && points.size() > 1 && ImGui.menuItem("Remove point")) {
            out = CurveMath.remove(points, asked);
        }
        if (ImGui.menuItem("Copy")) {
            ImGui.setClipboardText(PrefabFiles.inline(CurveMath.json(points)));
        }
        if (ImGui.menuItem("Paste")) {
            JsonValue pasted = pasted();
            if (pasted != null && pasted.child != null && pasted.child.isArray() && pasted.child.size == 2
                    && pasted.child.get(1).isNumber()) {
                out = CurveMath.curve(pasted);
            }
        }
        ImGui.separator();
        float height = Math.max(CurveMath.highest(points), 1e-3f);
        for (Map.Entry<String, List<Point>> each : CurveMath.READY.entrySet()) {
            if (ImGui.menuItem(each.getKey())) {
                out = CurveMath.scaled(each.getValue(), height);
            }
        }
        ImGui.endPopup();
        return out;
    }

    private static JsonValue pasted() {
        try {
            String text = ImGui.getClipboardText();
            return text == null || text.length() > 10_000 ? null : EffectDocument.parse(text);
        } catch (RuntimeException e) {
            return null;   // something else was copied
        }
    }

    // ---- gradients ----

    /** Ready gradients: fire, and what fades. */
    private static final Map<String, String> READY = Map.of(
            "Fire", "[[0, \"#fff0c0\"], [0.3, \"#ff9a30\"], [0.7, \"#c0300cc0\"], [1, \"#30100000\"]]",
            "Smoke", "[[0, \"#80808000\"], [0.15, \"#808080a0\"], [1, \"#50505000\"]]",
            "Magic", "[[0, \"#ffffff\"], [0.3, \"#a070ff\"], [1, \"#3020ff00\"]]",
            "Fade out", "[[0, \"#ffffff\"], [1, \"#ffffff00\"]]");

    /** Draws a gradient with its stops and the colour of the chosen one; the new list, or null. */
    JsonValue gradient(String id, JsonValue value) {
        List<Stop> stops = CurveMath.gradient(value);
        List<Stop> now = null;
        float width = Math.max(60f, ImGui.calcItemWidth());
        float bar = 22f;
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##gradient" + id, width, bar + 12f, ImGuiButtonFlags.MouseButtonLeft
                | ImGuiButtonFlags.MouseButtonRight);
        boolean over = ImGui.isItemHovered();
        boolean mine = id.equals(held);
        float mx = ImGui.getMousePosX();
        float time = (mx - x0) / width;
        int near = -1;
        float best = NEAR;
        for (int i = 0; i < stops.size(); i++) {
            float d = Math.abs(x0 + stops.get(i).time() * width - mx);
            if (d < best) {
                best = d;
                near = i;
            }
        }
        if (over && ImGui.isMouseDoubleClicked(0) && near < 0) {
            now = CurveMath.addStop(stops, time);
            chosen = id;
            stop = CurveMath.place(stops.stream().map(Stop::time).toList(), time);
        } else if (ImGui.isItemActivated() && ImGui.isMouseDown(0) && near >= 0) {
            held = chosen = id;
            point = stop = near;
        } else if (mine && ImGui.isItemActive() && point < stops.size()) {
            if (ImGui.getIO().getMouseDeltaX() != 0f) {
                now = CurveMath.moveStop(stops, point, time);
            }
        } else if (mine && !ImGui.isMouseDown(0)) {
            held = null;
        }
        if (over && ImGui.isMouseClicked(1)) {
            asked = near;
            ImGui.openPopup("gradientMenu" + id);
        }
        if (over) {
            ImGui.setItemTooltip("Click a stop for its colour, drag it; double-click adds one; right click for more");
        }
        int lit = id.equals(chosen) ? Math.min(stop, stops.size() - 1) : 0;
        bar(stops, lit, x0, y0, width, bar);
        Color c = stops.get(lit).color();
        float[] rgba = {c.r, c.g, c.b, c.a};
        if (ImGui.colorEdit4("##stop" + id, rgba)) {
            now = new java.util.ArrayList<>(stops);
            now.set(lit, new Stop(stops.get(lit).time(), new Color(rgba[0], rgba[1], rgba[2], rgba[3])));
        }
        List<Stop> chosenOne = gradientMenu(id, stops);
        now = chosenOne == null ? now : chosenOne;
        return now == null ? null : CurveMath.gradientJson(now);
    }

    private static void bar(List<Stop> stops, int lit, float x0, float y0, float width, float bar) {
        ImDrawList list = ImGui.getWindowDrawList();
        for (float x = 0f; x < width; x += bar / 2f) {   // seen through what is not whole
            int column = (int) (x / (bar / 2f));
            for (int row = 0; row < 2; row++) {
                list.addRectFilled(x0 + x, y0 + row * bar / 2f, x0 + Math.min(width, x + bar / 2f),
                        y0 + (row + 1) * bar / 2f, (column + row) % 2 == 0 ? 0xff505050 : 0xff303030);
            }
        }
        float from = 0f;
        Color a = stops.get(0).color();
        for (Stop s : stops) {
            part(list, x0 + from * width, x0 + s.time() * width, y0, bar, a, s.color());
            from = s.time();
            a = s.color();
        }
        part(list, x0 + from * width, x0 + width, y0, bar, a, a);
        for (int i = 0; i < stops.size(); i++) {
            float x = x0 + stops.get(i).time() * width;
            list.addTriangleFilled(x, y0 + bar, x - 5f, y0 + bar + 10f, x + 5f, y0 + bar + 10f,
                    i == lit ? 0xffffffff : 0xffa0a0a0);
        }
    }

    private static void part(ImDrawList list, float x0, float x1, float y0, float bar, Color a, Color b) {
        if (x1 > x0) {
            int left = packed(a);
            int right = packed(b);
            list.addRectFilledMultiColor(x0, y0, x1, y0 + bar, left, right, right, left);
        }
    }

    /** As imgui has colours. */
    static int packed(Color c) {
        return (int) (c.a * 255f) << 24 | (int) (c.b * 255f) << 16 | (int) (c.g * 255f) << 8 | (int) (c.r * 255f);
    }

    private List<Stop> gradientMenu(String id, List<Stop> stops) {
        List<Stop> out = null;
        if (!ImGui.beginPopup("gradientMenu" + id)) {
            return null;
        }
        if (asked >= 0 && asked < stops.size() && stops.size() > 1 && ImGui.menuItem("Remove stop")) {
            out = CurveMath.remove(stops, asked);
        }
        if (ImGui.menuItem("Copy")) {
            ImGui.setClipboardText(PrefabFiles.inline(CurveMath.gradientJson(stops)));
        }
        if (ImGui.menuItem("Paste")) {
            JsonValue pasted = pasted();
            if (pasted != null && pasted.child != null && pasted.child.isArray() && pasted.child.size == 2
                    && pasted.child.get(1).isString()) {
                out = CurveMath.gradient(pasted);
            }
        }
        ImGui.separator();
        for (String each : READY.keySet().stream().sorted().toList()) {
            if (ImGui.menuItem(each)) {
                out = CurveMath.gradient(EffectDocument.parse(READY.get(each)));
            }
        }
        ImGui.endPopup();
        return out;
    }
}
