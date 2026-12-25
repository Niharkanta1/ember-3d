package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.shapes.LevelShape;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws a greybox shape (F3-170): its base on a surface, then its height, by the pointer or by typed numbers. Knows
 * nothing of ImGui, the world or files; {@link #parts} is what there is so far.
 */
final class ShapeTool {

    /** What is drawn. */
    enum What {
        BOX("Box"), RAMP("Ramp"), STAIRS("Stairs"), CYLINDER("Cylinder"), ARCH("Arch"), WALL("Wall"),
        OUTLINE("Outline"), ROOM("Room"), OUTLINE_ROOM("Room by outline"), DOOR("Door"), WINDOW("Window");

        final String word;

        What(String word) {
            this.word = word;
        }

        /** Whether it goes into a wall that is there. */
        boolean isOpening() {
            return this == DOOR || this == WINDOW;
        }

        boolean isRoom() {
            return this == ROOM || this == OUTLINE_ROOM;
        }

        boolean isOutline() {
            return this == OUTLINE || this == OUTLINE_ROOM;
        }

        /** Whether it always stands upright. */
        private boolean stands() {
            return isRoom() || isOutline() || this == WALL;
        }
    }

    enum Stage { START, BASE, HEIGHT }

    /**
     * One object of what is drawn.
     *
     * @param shape null for the group that the others belong to
     * @param at of the group; of its parts seen from it; of a single shape in the world
     */
    record Part(String name, JsonValue shape, Vector3 at, Quaternion turn) {
    }

    /** Metres; a base smaller than this was a click, not a drag. */
    private static final float DRAG = 0.05f;
    private static final float LEAST = 0.05f;
    private static final float CLOSE = 0.3f;

    final What what;
    private final GreyboxSettings settings;
    private Stage stage = Stage.START;

    // The plane that is drawn on: its directions, and how far along its normal it is.
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 back = new Vector3();
    private final Quaternion turn = new Quaternion();
    private float level;
    private boolean onSurface;

    private float a0;
    private float b0;
    private float a1;
    private float b1;
    private float pulled;
    private int quarters;
    private final FloatArray corners = new FloatArray();
    private final StringBuilder[] typed = {new StringBuilder(), new StringBuilder(), new StringBuilder()};
    private int field;
    private String problem = "";

    ShapeTool(What what, GreyboxSettings settings) {
        this.what = what;
        this.settings = settings;
    }

    Stage stage() {
        return stage;
    }

    /** Why there is no shape yet, or an empty text. */
    String problem() {
        return problem;
    }

    // ---- The pointer ----

    /**
     * The mouse was pressed.
     *
     * @param point on a surface or on the ground
     * @param surface whether something is there
     * @return whether the shape is done
     */
    boolean press(Vector3 point, Vector3 normal, boolean surface, float step) {
        switch (stage) {
            case START -> {
                plane(point, normal);
                onSurface = surface;
                a0 = snapped(right.dot(point), step);
                b0 = snapped(back.dot(point), step);
                a1 = a0;
                b1 = b0;
                corners.clear();
                if (what.isOutline()) {
                    corners.add(a0, b0);
                }
                stage = Stage.BASE;
                return false;
            }
            case BASE -> {
                if (!what.isOutline()) {
                    return based();
                }
                if (corners.size >= 6 && nearFirst()) {
                    return close();
                }
                if (Math.abs(a1 - corners.get(corners.size - 2)) + Math.abs(b1 - corners.peek()) > DRAG) {
                    corners.add(a1, b1);
                }
                return false;
            }
            default -> {
                return !parts().isEmpty();
            }
        }
    }

    /** The mouse was let go. @return whether the shape is done */
    boolean release() {
        return stage == Stage.BASE && !what.isOutline() && Math.abs(a1 - a0) + Math.abs(b1 - b0) > DRAG && based();
    }

    /** The mouse has moved. */
    void move(Ray ray, float step) {
        if (stage == Stage.BASE) {
            float down = up.dot(ray.direction);
            float distance = (level - up.dot(ray.origin)) / down;
            if (Math.abs(down) > 1e-4f && distance > 0f && distance < 3000f) {
                Vector3 p = ray.getEndPoint(new Vector3(), distance);
                a1 = snapped(right.dot(p), step);
                b1 = snapped(back.dot(p), step);
            }
        } else if (stage == Stage.HEIGHT && Math.abs(up.dot(ray.direction)) < 0.995f) {
            float to = ShapeHandles.nearest(place(a1, b1, 0f), up, ray);
            pulled = Math.max(step > 0f ? step : LEAST, snapped(to, step));
        }
    }

    private boolean nearFirst() {
        return Math.abs(a1 - corners.first()) < CLOSE && Math.abs(b1 - corners.get(1)) < CLOSE;
    }

    /** The outline ends where it began. @return whether the shape is done */
    boolean close() {
        if (stage != Stage.BASE || corners.size < 6) {
            return false;
        }
        a1 = corners.first();
        b1 = corners.get(1);
        return based();
    }

    /** The base is drawn. */
    private boolean based() {
        boolean some = !parts().isEmpty();
        if (some && what.isRoom()) {
            return true;
        }
        if (some) {
            stage = Stage.HEIGHT;
            field = 2;
            pulled = what == What.WALL ? settings.height[0] : LEAST;
        }
        return false;
    }

    /** Takes back the last step. @return false when there was none */
    boolean back() {
        if (stage == Stage.START) {
            return false;
        }
        if (what.isOutline() && stage == Stage.BASE && corners.size > 2) {
            corners.size -= 2;
            return true;
        }
        stage = Stage.START;
        for (StringBuilder each : typed) {
            each.setLength(0);
        }
        field = 0;
        quarters = 0;
        return true;
    }

    // ---- Keys ----

    void type(char c) {
        StringBuilder into = typed[field];
        if (stage != Stage.START && into.length() < 8 && (c != '.' || into.indexOf(".") < 0)) {
            into.append(c);
        }
    }

    void untype() {
        StringBuilder from = typed[field];
        from.setLength(Math.max(0, from.length() - 1));
    }

    /** On to the next number: width, depth, height. */
    void next() {
        field = what.isOutline() ? 2 : what == What.WALL ? field == 0 ? 2 : 0 : (field + 1) % 3;
    }

    /** Enter: what is there is taken. @return whether the shape is done */
    boolean enter() {
        if (stage == Stage.BASE && what.isOutline()) {
            return close();
        }
        if (stage == Stage.BASE && !what.isRoom() && number(2) == 0f) {
            return based();
        }
        return stage != Stage.START && !parts().isEmpty();
    }

    /** Ramps, stairs and arches look another way. */
    void quarter() {
        quarters++;
    }

    private float number(int index) {
        try {
            return typed[index].length() == 0 ? 0f : Float.parseFloat(typed[index].toString());
        } catch (NumberFormatException e) {   // a point alone
            return 0f;
        }
    }

    // ---- What there is ----

    private void plane(Vector3 point, Vector3 normal) {
        if (what.stands() || normal.y > 0.7f || normal.isZero()) {
            up.set(Vector3.Y);
            right.set(Vector3.X);
        } else {
            up.set(normal).nor();
            if (Math.abs(up.y) > 0.7f) {   // from a ceiling down
                right.set(Vector3.X);
                right.mulAdd(up, -right.dot(up)).nor();
            } else {
                right.set(Vector3.Y).crs(up).nor();
            }
        }
        back.set(right).crs(up).nor();
        turn.setFromMatrix(new Matrix4().set(right, up, back, Vector3.Zero)).nor().conjugate();   // it sets rows
        level = up.dot(point);
    }

    private static float snapped(float value, float step) {
        return step > 0f ? Math.round(value / step) * step : value;
    }

    private Vector3 place(float a, float b, float c) {
        return new Vector3().mulAdd(right, a).mulAdd(back, b).mulAdd(up, level + c);
    }

    private float width() {
        return number(0) > 0f ? number(0) * (a1 < a0 ? -1f : 1f) : a1 - a0;
    }

    private float depth() {
        return number(1) > 0f ? number(1) * (b1 < b0 ? -1f : 1f) : b1 - b0;
    }

    private float height() {
        return number(2) > 0f ? number(2) : what.isRoom() || what == What.WALL && stage == Stage.BASE
                ? settings.height[0] : stage == Stage.HEIGHT ? pulled : LEAST;
    }

    /** The outline with the corner under the pointer, without one that is there already. */
    private float[] outline() {
        FloatArray out = new FloatArray(corners);
        if (stage == Stage.BASE && Math.abs(a1 - out.get(out.size - 2)) + Math.abs(b1 - out.peek()) > DRAG
                && !nearFirst()) {
            out.add(a1, b1);
        }
        return out.toArray();
    }

    /** What would be made now; empty when nothing can be, and then {@link #problem} says why. */
    List<Part> parts() {
        problem = "";
        if (stage == Stage.START || what.isOpening()) {
            return List.of();
        }
        try {
            return what.isOutline() ? outlined() : what == What.WALL ? wall() : what == What.ROOM ? room() : single();
        } catch (IllegalArgumentException e) {   // too small, or it crosses itself
            problem = e.getMessage();
            return List.of();
        }
    }

    private String material(String fitting) {
        return settings.material.isEmpty() ? "ember.greybox." + fitting : settings.material;
    }

    private static float exact(float v) {
        return MapDocument.rounded(v);
    }

    private List<Part> single() {
        float w = exact(Math.abs(width()));
        float d = exact(Math.abs(depth()));
        float h = exact(height());
        int quarter = quarters;
        if (what == What.RAMP || what == What.STAIRS) {   // up the way it was drawn
            quarter += d >= w ? depth() <= 0f ? 0 : 2 : width() <= 0f ? 1 : 3;
        } else if (what == What.ARCH) {
            quarter += w >= d ? 0 : 1;
        }
        boolean across = quarter % 2 == 1;
        float x = across ? d : w;
        float z = across ? w : d;
        float a = a0 + width() / 2f;
        float b = b0 + depth() / 2f;
        LevelShape shape = switch (what) {
            case RAMP -> LevelShape.ramp(x, h, z).withMaterial(material("climb"));
            case STAIRS -> LevelShape.stairs(x, h, z, MathUtils.clamp((int) Math.ceil(h / settings.stepRise[0] - 1e-3),
                    1, 200)).withMaterial(material("climb"));
            case CYLINDER -> {
                float size = Math.min(w, d);
                a = a0 + Math.copySign(size, width()) / 2f;
                b = b0 + Math.copySign(size, depth()) / 2f;
                yield LevelShape.cylinder(size / 2f, h, settings.sides[0]).withMaterial(material("cover"));
            }
            case ARCH -> LevelShape.arch(x, h, z, exact(Math.min(settings.thickness[0], Math.min(x / 4f, h / 3f))), 12)
                    .withMaterial(material("wall"));
            default -> LevelShape.box(x, h, z).withMaterial(material("cover"));
        };
        return List.of(new Part(what.word.toLowerCase(Locale.ROOT), shape.write(), place(a, b, 0f),
                new Quaternion(turn).mul(new Quaternion(Vector3.Y, quarter % 4 * 90f))));
    }

    private List<Part> wall() {
        float da = a1 - a0;
        float db = b1 - b0;
        float drawn = (float) Math.sqrt(da * da + db * db);
        float length = number(0) > 0f ? number(0) : drawn;
        if (drawn == 0f) {
            da = 1f;
            drawn = 1f;
        }
        LevelShape shape = LevelShape.wall(exact(length), exact(height()), settings.thickness[0], List.of())
                .withMaterial(material("wall"));
        return List.of(new Part("wall", shape.write(),
                place(a0 + da / drawn * length / 2f, b0 + db / drawn * length / 2f, 0f), along(da, db)));
    }

    /** The turn of a wall whose width goes this way. */
    private static Quaternion along(float x, float z) {
        return new Quaternion(Vector3.Y, MathUtils.atan2(-z, x) * MathUtils.radiansToDegrees);
    }

    /** Whether a floor on this level would lie in another; then it lies on it. */
    private float lift() {
        return onSurface ? settings.thickness[0] : 0f;
    }

    private List<Part> room() {
        float t = settings.thickness[0];
        float h = exact(height());
        float w = exact(Math.abs(width()));
        float d = exact(Math.abs(depth()));
        float lift = lift();
        LevelShape floor = LevelShape.box(w + 2f * t, t, d + 2f * t);
        List<Part> out = new ArrayList<>();
        out.add(new Part("room", null, place(a0 + width() / 2f, b0 + depth() / 2f, 0f), new Quaternion()));
        out.add(part("floor", floor.withMaterial(material("floor")), 0f, lift - t, 0f, 0f));
        LevelShape across = LevelShape.wall(w + 2f * t, h, t, List.of()).withMaterial(material("wall"));
        LevelShape between = LevelShape.wall(d, h, t, List.of()).withMaterial(material("wall"));
        out.add(part("wall-north", across, 0f, lift, -(d + t) / 2f, 0f));
        out.add(part("wall-south", across, 0f, lift, (d + t) / 2f, 0f));
        out.add(part("wall-east", between, (w + t) / 2f, lift, 0f, 90f));
        out.add(part("wall-west", between, -(w + t) / 2f, lift, 0f, 90f));
        if (settings.ceiling) {
            out.add(part("ceiling", floor.withMaterial(material("wall")), 0f, lift + h, 0f, 0f));
        }
        return out;
    }

    private static Part part(String name, LevelShape shape, float x, float y, float z, float yaw) {
        return new Part(name, shape.write(), new Vector3(x, y, z), new Quaternion(Vector3.Y, yaw));
    }

    private List<Part> outlined() {
        float[] line = outline();
        float a = 0f;
        float b = 0f;
        for (int i = 0; i < line.length; i += 2) {
            a += line[i] / (line.length / 2);
            b += line[i + 1] / (line.length / 2);
        }
        a = snapped(a, 0.25f);
        b = snapped(b, 0.25f);
        for (int i = 0; i < line.length; i += 2) {
            line[i] = exact(line[i] - a);
            line[i + 1] = exact(line[i + 1] - b);
        }
        if (what == What.OUTLINE) {
            LevelShape shape = LevelShape.prism(line, exact(height())).withMaterial(material("floor"));
            return List.of(new Part("outline", shape.write(), place(a, b, 0f), new Quaternion()));
        }
        float t = settings.thickness[0];
        float h = exact(height());
        float lift = lift();
        LevelShape floor = LevelShape.prism(line, t).withMaterial(material("floor"));
        List<Part> out = new ArrayList<>();
        out.add(new Part("room", null, place(a, b, 0f), new Quaternion()));
        out.add(part("floor", floor, 0f, lift - t, 0f, 0f));
        float[] round = LevelShapeLines.counterClockwise(line);
        int n = round.length / 2;
        for (int i = 0; i < n; i++) {
            float x = round[i * 2];
            float z = round[i * 2 + 1];
            float dx = round[(i + 1) % n * 2] - x;
            float dz = round[(i + 1) % n * 2 + 1] - z;
            float length = (float) Math.sqrt(dx * dx + dz * dz);
            dx /= length;
            dz /= length;
            float before = LevelShapeLines.reach(round, i, t, true);
            float after = LevelShapeLines.reach(round, (i + 1) % n, t, false);
            float middle = (length + after - before) / 2f;
            LevelShape wall = LevelShape.wall(exact(length + before + after), h, t, List.of())
                    .withMaterial(material("wall"));
            out.add(new Part("wall", wall.write(), new Vector3(x + dx * middle - dz * t / 2f, lift,
                    z + dz * middle + dx * t / 2f), along(dx, dz)));
        }
        if (settings.ceiling) {
            out.add(part("ceiling", floor.withMaterial(material("wall")), 0f, lift + h, 0f, 0f));
        }
        return out;
    }

    // ---- What the view shows beside it ----

    /** The corners of the base on the plane, in the world, for lines; empty before one is drawn. */
    List<Vector3> base(float above) {
        List<Vector3> out = new ArrayList<>();
        if (stage == Stage.START || what.isOpening()) {
            return out;
        }
        if (what.isOutline()) {
            float[] line = outline();
            for (int i = 0; i < line.length; i += 2) {
                out.add(place(line[i], line[i + 1], above));
            }
        } else if (what == What.WALL) {
            out.add(place(a0, b0, above));
            out.add(place(a1, b1, above));
        } else {
            float a = a0 + width();
            float b = b0 + depth();
            out.add(place(a0, b0, above));
            out.add(place(a, b0, above));
            out.add(place(a, b, above));
            out.add(place(a0, b, above));
        }
        return out;
    }

    /** Whether height is up, so that the player's measures say something. */
    boolean isUpright() {
        return stage != Stage.START && up.y > 0.99f;
    }

    /** The measures so far; the one that typed numbers go to is in brackets. */
    String measures() {
        if (stage == Stage.START) {
            return "";
        }
        String h = named(2, height());
        if (what.isOutline()) {
            return corners.size / 2 + " corners, height " + h;
        }
        if (what == What.WALL) {
            return named(0, (float) Math.sqrt((a1 - a0) * (a1 - a0) + (b1 - b0) * (b1 - b0))) + " x " + h;
        }
        String base = named(0, Math.abs(width())) + " x " + named(1, Math.abs(depth()));
        return stage == Stage.BASE && !what.isRoom() && number(2) == 0f ? base : base + " x " + h;
    }

    private String named(int index, float value) {
        String text = typed[index].length() > 0 ? typed[index].toString() : String.format(Locale.ROOT, "%.2f", value);
        return (typed[index].length() > 0 && field == index ? "[" + text + "]" : text) + " m";
    }

    String hint() {
        if (what.isOpening()) {
            return "Click on a wall; Esc ends";
        }
        return switch (stage) {
            case START -> what.isOutline() ? "Click the corners; Esc ends" : "Drag the base on any surface; Esc ends";
            case BASE -> what.isOutline() ? "Click the next corner; the first one or Enter closes it, Esc takes one back"
                    : "Let go, or type numbers: 4 Tab 6 Enter; Ctrl leaves the grid";
            case HEIGHT -> "Move for the height and click, or type it; Tab the other measures, R turns, Esc drops";
        };
    }
}
