package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.debug.DebugOverlay;
import imgui.ImGui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The paths and waters of the open terrain (F3-115): drawn with the mouse, and their settings in its panel. */
final class TerrainLines {

    static final String WATERS = "waters";
    private static final List<String> NAV = List.of("water", "block", "walk");
    private static final Color LINE = new Color(0.75f, 0.65f, 0.4f, 1f);
    private static final Color CHOSEN = new Color(1f, 0.8f, 0.3f, 1f);
    private static final Color POINT = new Color(1f, 1f, 1f, 1f);
    private static final Color WATER = new Color(0.4f, 0.8f, 1f, 1f);

    private final TerrainEditor land;
    private final PrefabPanel texts;
    int path = -1;
    int point = -1;
    int water = -1;
    private boolean moving;
    private String layer;
    private float width = 3f;
    private float ease = 2.5f;
    private float depth = 1.5f;
    private boolean outline;
    private List<float[]> corners = new ArrayList<>();

    private final float[] f1 = new float[1];

    TerrainLines(TerrainEditor land, PrefabPanel texts) {
        this.land = land;
        this.texts = texts;
    }

    private List<TerrainPath> paths() {
        return TerrainPath.of(land.state().settings);
    }

    private void setPaths(String key, String label, UnaryOperator<List<TerrainPath>> change) {
        // from what is shown, and not from the step's start: a point that was put down may be dragged on at once
        JsonValue next = TerrainPath.with(land.state().settings, change.apply(new ArrayList<>(paths())));
        land.edit(key, label, g -> g.withSettings(next));
    }

    private void setPath(String key, String label, int at, TerrainPath next) {
        setPaths(key, label, all -> {
            all.set(at, next);
            return all;
        });
    }

    List<JsonValue> waters() {
        return EnvironmentDocument.list(land.state().settings, WATERS);
    }

    private void setWaters(String key, String label, UnaryOperator<List<JsonValue>> change) {
        JsonValue all = EnvironmentDocument.withList(land.state().settings, WATERS, change);
        JsonValue next = all.get(WATERS).size == 0 ? PrefabPanel.with(all, WATERS, null) : all;
        land.edit(key, label, g -> g.withSettings(next));
    }

    /** What was undone may have been what is chosen. */
    private void check() {
        List<TerrainPath> all = paths();
        if (path >= all.size()) {
            path = -1;
        }
        if (path < 0 || point >= all.get(path).points().size()) {
            point = -1;
        }
        water = water >= waters().size() ? -1 : water;
    }

    // ---- The mouse. Places are from the terrain's corner; what is kept counts from its middle ----

    boolean isMoving() {
        return moving;
    }

    boolean isChosen() {
        return path >= 0 || water >= 0 || !corners.isEmpty();
    }

    /** Lets go of what is chosen. */
    void leave() {
        moving = false;
        path = -1;
        point = -1;
        water = -1;
        corners = new ArrayList<>();
    }

    /**
     * Works on paths.
     *
     * @param near metres in which a point is meant
     */
    void path(Vector3 at, boolean pressed, boolean down, float near) {
        check();
        if (at == null) {
            moving &= down;
            return;
        }
        float x = at.x - land.state().sizeX() / 2f;
        float z = at.z - land.state().sizeZ() / 2f;
        if (pressed) {
            land.nextStep();
            press(x, z, near);
            moving = point >= 0;
        } else if (moving && path >= 0 && point >= 0) {
            TerrainPath its = paths().get(path);
            float[] now = its.points().get(point);
            if (down && (now[0] != x || now[1] != z)) {
                List<float[]> points = new ArrayList<>(its.points());
                points.set(point, new float[] {x, z});
                setPath(land.key(), "Change a path", path, its.withPoints(points));
            }
        }
        moving &= down;
    }

    private void press(float x, float z, float near) {
        List<TerrainPath> all = paths();
        if (path < 0) {
            for (int i = 0; i < all.size(); i++) {
                if (part(all.get(i), x, z, Math.max(near, all.get(i).width() / 2f)) >= 0
                        || find(all.get(i).points(), x, z, near) >= 0) {
                    choose(i);
                    point = find(all.get(i).points(), x, z, near);
                    return;
                }
            }
            List<String> layers = TerrainPath.layers(land.state().settings);
            String its = layer != null && layers.contains(layer) ? layer : layers.get(layers.size() - 1);
            setPaths(land.key(), "Draw a path", list -> {
                list.add(new TerrainPath(its, width, ease, List.of(new float[] {x, z})));
                return list;
            });
            path = all.size();
            point = 0;
            return;
        }
        TerrainPath its = all.get(path);
        int hit = find(its.points(), x, z, near);
        if (hit >= 0) {
            point = hit;
            return;
        }
        int part = part(its, x, z, Math.max(near, its.width() / 2f));
        int put = part >= 0 ? part + 1 : point == 0 && its.points().size() > 1 ? 0 : its.points().size();
        List<float[]> points = new ArrayList<>(its.points());
        points.add(put, new float[] {x, z});
        setPath(land.key(), "Draw a path", path, its.withPoints(points));
        point = put;
    }

    private void choose(int number) {
        path = number;
        point = -1;
        if (number >= 0) {
            TerrainPath its = paths().get(number);
            layer = its.layer();
            width = its.width();
            ease = its.ease();
        }
    }

    private static int find(List<float[]> points, float x, float z, float near) {
        int best = -1;
        double least = near;
        for (int i = 0; i < points.size(); i++) {
            double d = Math.hypot(points.get(i)[0] - x, points.get(i)[1] - z);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    /** The point before the part of a path's line that goes by a place, or -1. */
    private static int part(TerrainPath path, float x, float z, float near) {
        for (int i = 0; i + 1 < path.points().size(); i++) {
            int from = Math.max(0, i - 1);
            float[] line = path.withPoints(path.points().subList(from, Math.min(path.points().size(), i + 3))).line(1f);
            float[] a = path.points().get(i);
            float[] b = path.points().get(i + 1);
            boolean on = false;
            for (int k = 0; k < line.length; k += 2) {
                on |= line[k] == a[0] && line[k + 1] == a[1];
                if (on && Math.hypot(line[k] - x, line[k + 1] - z) < near) {
                    return i;
                }
                if (on && line[k] == b[0] && line[k + 1] == b[1]) {
                    break;
                }
            }
        }
        return -1;
    }

    void water(Vector3 at, boolean pressed, float near) {
        check();
        if (at == null || !pressed) {
            return;
        }
        float x = at.x - land.state().sizeX() / 2f;
        float z = at.z - land.state().sizeZ() / 2f;
        if (outline) {
            if (corners.size() >= 3 && find(corners.subList(0, 1), x, z, Math.max(near, 1f)) == 0) {
                closeOutline();
            } else {
                corners.add(new float[] {x, z});
            }
            return;
        }
        int there = land.waterOf(at.x, at.z);
        if (there >= waters().size()) {
            land.say("This lake begins in a piece that is not open: open the ground there to change it");
            return;
        }
        if (there >= 0) {
            water = there;
            return;
        }
        lake(x, z, at.y + depth);
    }

    void lake(float x, float z, float height) {
        JsonValue made = made(height);
        made.addChild("from", TerrainPath.place(x, z));
        add(made);
    }

    private JsonValue made(float height) {
        JsonValue made = new JsonValue(JsonValue.ValueType.object);
        made.addChild("height", new JsonValue(Math.round(height * 100f) / 100f));
        return made;
    }

    private void add(JsonValue made) {
        if (waters().size() >= 16) {
            land.say("A terrain has up to 16 waters");
            return;
        }
        land.nextStep();
        water = waters().size();
        setWaters(land.key(), "Add water", all -> {
            all.add(made);
            return all;
        });
        land.nextStep();
    }

    private void closeOutline() {
        float lowest = Float.MAX_VALUE;
        JsonValue shape = new JsonValue(JsonValue.ValueType.array);
        for (float[] c : corners) {
            lowest = Math.min(lowest, land.state().ground(c[0] + land.state().sizeX() / 2f,
                    c[1] + land.state().sizeZ() / 2f));
            shape.addChild(TerrainPath.place(c[0], c[1]));
        }
        JsonValue made = made(lowest + depth);
        made.addChild("shape", shape);
        corners = new ArrayList<>();
        outline = false;
        add(made);
    }

    void height(int number, float height) {
        setWaters("water height " + number, "Change the water", all -> {
            all.set(number, PrefabPanel.with(all.get(number), "height", new JsonValue(Math.round(height * 100f)
                    / 100f)));
            return all;
        });
    }

    /** Deletes the chosen point, path or water. */
    void delete() {
        check();
        land.nextStep();
        if (water >= 0) {
            int its = water;
            setWaters(land.key(), "Remove water", all -> {
                all.remove(its);
                return all;
            });
            water = -1;
        } else if (path >= 0) {
            TerrainPath its = paths().get(path);
            int number = path;
            if (point >= 0 && its.points().size() > 2) {
                List<float[]> points = new ArrayList<>(its.points());
                points.remove(point);
                setPath(land.key(), "Remove a point", number, its.withPoints(points));
                point = -1;
            } else {
                setPaths(land.key(), "Remove a path", all -> {
                    all.remove(number);
                    return all;
                });
                choose(-1);
            }
        }
        land.nextStep();
    }

    // ---- Lines in the scene ----

    void shapes(DebugOverlay debug, boolean ofPaths) {
        check();
        if (!ofPaths) {
            for (int i = 0; i < corners.size(); i++) {
                float[] a = corners.get(i);
                land.dot(debug, a[0], a[1], i == 0 ? CHOSEN : WATER);
                if (i > 0) {
                    line(debug, corners.get(i - 1), a, WATER);
                }
            }
            if (water >= 0 && waters().get(water).get("from") != null) {
                JsonValue from = waters().get(water).get("from");
                land.dot(debug, from.getFloat(0), from.getFloat(1), CHOSEN);
            }
            return;
        }
        List<TerrainPath> all = paths();
        for (int i = 0; i < all.size(); i++) {
            float[] line = all.get(i).line(Math.max(1f, land.state().spacing));
            for (int k = 2; k + 1 < line.length; k += 2) {
                line(debug, new float[] {line[k - 2], line[k - 1]}, new float[] {line[k], line[k + 1]},
                        i == path ? CHOSEN : LINE);
            }
            for (int k = 0; k < all.get(i).points().size() && (i == path || line.length == 0); k++) {
                float[] p = all.get(i).points().get(k);
                land.dot(debug, p[0], p[1], k == point && i == path ? CHOSEN : POINT);
            }
        }
    }

    private void line(DebugOverlay debug, float[] a, float[] b, Color colour) {
        land.overGround(debug, a[0], a[1], b[0], b[1], colour);
    }

    // ---- The panel ----

    void drawPaths() {
        check();
        List<TerrainPath> all = paths();
        for (int i = 0; i < all.size(); i++) {
            TerrainPath p = all.get(i);
            if (ImGui.selectable("path " + (i + 1) + ": " + p.layer() + ", " + p.points().size() + " points##path" + i,
                    path == i)) {
                choose(path == i ? -1 : i);
            }
        }
        if (path < 0) {
            ImGui.textDisabled(all.isEmpty() ? "Click on the ground to begin a path."
                    : "Click beside the paths to begin another.");
        } else {
            if (ImGui.button("Done")) {
                choose(-1);
            }
            ImGui.setItemTooltip("Escape in the scene; the next click then begins another path");
            ImGui.sameLine();
            if (ImGui.button("Remove")) {
                point = -1;
                delete();
                return;
            }
        }
        TerrainPath its = path < 0 ? null : all.get(path);
        f1[0] = width;
        if (ImGui.dragFloat("width, m", f1, 0.05f, 0.5f, 60f, "%.1f")) {
            width = Math.max(0.5f, f1[0]);
        }
        boolean changed = its != null && width != its.width();
        f1[0] = ease;
        if (ImGui.dragFloat("sides, m", f1, 0.05f, 0f, 60f, "%.1f")) {
            ease = Math.max(0f, f1[0]);
        }
        changed |= its != null && ease != its.ease();
        ImGui.setItemTooltip("From the path's edge until the ground is as it was");
        List<String> layers = TerrainPath.layers(land.state().settings);
        String now = layer != null ? layer : layers.get(layers.size() - 1);
        if (ImGui.beginCombo("layer", now)) {
            for (String each : layers) {
                if (ImGui.selectable(each, each.equals(now))) {
                    layer = each;
                }
            }
            ImGui.endCombo();
        }
        changed |= its != null && layer != null && !layer.equals(its.layer());
        if (changed) {
            setPath("path " + path, "Change a path", path, new TerrainPath(layer, width, ease, its.points()));
        }
    }

    /** The asset to open, or null. */
    String drawWaters() {
        check();
        String open = null;
        List<JsonValue> all = waters();
        for (int i = 0; i < all.size(); i++) {
            if (ImGui.selectable("water " + (i + 1) + ": " + all.get(i).getFloat("height", 0f) + " m##water" + i,
                    water == i)) {
                water = water == i ? -1 : i;
            }
        }
        if (water < 0) {
            f1[0] = depth;
            if (ImGui.dragFloat("deep, m", f1, 0.05f, 0.05f, 500f, "%.2f")) {
                depth = Math.max(0.05f, f1[0]);
            }
            ImGui.setItemTooltip("How far a new water stands over the clicked ground");
            if (ImGui.checkbox("draw an outline", outline)) {
                outline = !outline;
                corners = new ArrayList<>();
            }
            ImGui.setItemTooltip("Click its corners, and the first one again to close it. For canals and moats:\n"
                    + "a lake finds its shore by itself.");
            ImGui.textDisabled(outline ? corners.size() + " corners" : "Click into a hollow to fill it.");
            return null;
        }
        JsonValue its = all.get(water);
        String wrong = land.waterProblem(water);
        if (wrong != null) {
            ImGui.textWrapped(Character.toUpperCase(wrong.charAt(0)) + wrong.substring(1));
        }
        f1[0] = its.getFloat("height", 0f);
        if (ImGui.dragFloat("height, m", f1, 0.02f, 0f, 0f, "%.2f")) {
            height(water, f1[0]);
        }
        ImGui.pushID("material");
        String material = texts.pick("terrain water", "material", its.getString("material", ""), "material", null,
                () -> { });
        ImGui.popID();
        ImGui.setItemTooltip("Of the shader ember.water: its colours, waves and foam. Empty for the usual one");
        if (material != null) {
            put("material", material.isBlank() ? null : new JsonValue(material.trim()));
        }
        String now = its.getString("material", null);
        if (now != null && ImGui.button("Open the material")) {
            open = now;
        }
        String nav = its.getString("nav", NAV.get(0));
        if (ImGui.beginCombo("navmesh", nav)) {
            for (String each : NAV) {
                if (ImGui.selectable(each, each.equals(nav))) {
                    put("nav", each.equals(NAV.get(0)) ? null : new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
        f1[0] = its.getFloat("deep", 0.9f);
        if (ImGui.dragFloat("wade up to, m", f1, 0.02f, 0f, 1000f, "%.2f")) {
            put("deep", new JsonValue(Math.max(0f, f1[0])));
        }
        ImGui.setItemTooltip("Deeper than this characters do not go, and navmeshes have no ground");
        if (ImGui.button("Done")) {
            water = -1;
        }
        ImGui.sameLine();
        if (ImGui.button("Remove")) {
            delete();
        }
        return open;
    }

    private void put(String name, JsonValue value) {
        int its = water;
        setWaters("water " + its + " " + name, "Change the water", all -> {
            all.set(its, PrefabPanel.with(all.get(its), name, value));
            return all;
        });
    }
}
