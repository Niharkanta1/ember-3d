package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Plane;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import java.util.Locale;

/**
 * Moving, turning and scaling with Blender's keys (F3-107): the pointer or a typed number says how far, X, Y and Z
 * along what. It only works out the {@link PoseChange}; keys, the pointer and the things themselves are the editor's.
 */
final class TransformTool {

    enum Kind {
        MOVE("Move"), ROTATE("Rotate"), SCALE("Scale");

        final String word;

        Kind(String word) {
            this.word = word;
        }
    }

    /** What the pointer looks at. */
    interface View {
        /** @param x pixels from the left edge @param y pixels from the upper edge */
        Ray ray(float x, float y);

        /** Where a point of the world is, in the same pixels. */
        Vector2 onScreen(Vector3 point);

        /** Where the camera looks. */
        Vector3 direction();
    }

    /** With Shift the pointer counts only so much. */
    static final float FINE = 0.1f;
    private static final float LEAST_SCALE = 0.001f;
    private static final float FURTHEST = 5000f;   // a pointer near the horizon must not throw things away
    private static final String[] NAMES = {"X", "Y", "Z"};
    private static final Quaternion WORLD = new Quaternion();

    private final Kind kind;
    private final Vector3 pivot;
    private final Quaternion own;
    private final boolean each;
    private final View view;

    private final float startX;
    private final float startY;
    private float x;
    private float y;
    private double turned;       // radians, over any number of rounds
    private double lastAngle;

    private int axis = -1;       // 0 to 2, or -1 for none
    private boolean plane;       // everything but the axis
    private boolean ownAxes;
    private final StringBuilder typed = new StringBuilder();
    private boolean minus;

    private final Vector3 amounts = new Vector3();   // along the axes, for a move
    private float amount;                            // degrees or a factor
    private Vector3 held;        // the pointer's point is given: a surface or a corner, see moveBy

    /**
     * @param pivot what is turned and scaled round
     * @param own the turn of the things' own axes
     * @param each every thing turns and scales round its own place
     */
    TransformTool(Kind kind, Vector3 pivot, Quaternion own, boolean each, View view, float x, float y) {
        this.kind = kind;
        this.pivot = new Vector3(pivot);
        this.own = new Quaternion(own);
        this.each = each;
        this.view = view;
        this.startX = x;
        this.startY = y;
        this.x = x;
        this.y = y;
        this.amount = kind == Kind.SCALE ? 1f : 0f;
        this.lastAngle = angle();
    }

    Kind kind() {
        return kind;
    }

    /** X, Y or Z was pressed: along the world's axis, then the own one, then free again. */
    void axis(int pressed, boolean without) {
        if (axis != pressed || plane != without) {
            axis = pressed;
            plane = without;
            ownAxes = false;
        } else if (!ownAxes) {
            ownAxes = true;
        } else {
            axis = -1;
            plane = false;
            ownAxes = false;
        }
    }

    boolean isFree() {
        return axis < 0 && typed.isEmpty();
    }

    /** A number was typed: it is exact, whatever is in the way. */
    boolean isTyped() {
        return !typed.isEmpty();
    }

    /** What a move is bound to (F3-169). */
    Placer.Track track() {
        return axis < 0 ? Placer.Track.FREE : new Placer.Track(unit(axis), plane);
    }

    /** A digit, a point or a minus, which turns the sign round. */
    void type(char c) {
        if (c == '-') {
            minus = !minus;
        } else if (c != '.' || typed.indexOf(".") < 0) {
            typed.append(c);
        }
    }

    /** Takes the last typed sign back; without any the pointer counts again. */
    void untype() {
        if (!typed.isEmpty()) {
            typed.setLength(typed.length() - 1);
        } else {
            minus = false;
        }
    }

    /** The pointer went this far, in pixels. */
    void pointer(float dx, float dy, boolean fine) {
        x += dx * (fine ? FINE : 1f);
        y += dy * (fine ? FINE : 1f);
        double now = angle();
        double step = now - lastAngle;
        turned += step > Math.PI ? step - 2 * Math.PI : step < -Math.PI ? step + 2 * Math.PI : step;
        lastAngle = now;
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    /** Moves by exactly this in place of what the pointer says, until it is called with null. */
    void moveBy(Vector3 by) {
        held = by == null ? null : new Vector3(by);
    }

    /** What is to be done to the things, seen from where they started. @param step to snap to, 0 for none */
    PoseChange change(float step) {
        Vector3 move = new Vector3();
        Quaternion turn = new Quaternion();
        Vector3 factor = new Vector3(1f, 1f, 1f);
        Quaternion axes = ownAxes ? own : WORLD;
        Float number = number();
        switch (kind) {
            case MOVE -> {
                move(number, step);
                move.set(amounts);
                if (axis >= 0 && ownAxes) {
                    axes.transform(move);
                }
            }
            case ROTATE -> {
                Vector3 round = axis < 0 ? new Vector3(view.direction()).scl(-1f) : unit(axis);
                if (number != null) {
                    amount = number;
                } else {
                    double degrees = Math.toDegrees(turned) * (round.dot(view.direction()) > 0f ? -1 : 1);
                    amount = snapped((float) degrees, step);
                }
                turn.set(round, amount);
            }
            case SCALE -> {
                if (number != null) {
                    amount = number;
                } else {
                    Vector2 middle = view.onScreen(pivot);
                    amount = snapped(middle.dst(x, y) / Math.max(10f, middle.dst(startX, startY)), step);
                }
                float by = Math.max(LEAST_SCALE, amount);   // maps have no mirrored things
                factor.set(scaled(0) ? by : 1f, scaled(1) ? by : 1f, scaled(2) ? by : 1f);
            }
        }
        return new PoseChange(move, turn, factor, new Quaternion(axes), pivot, each);
    }

    private boolean scaled(int each) {
        return axis < 0 || plane != (each == axis);
    }

    /** Sets {@link #amounts}; where the pointer says nothing they stay. */
    private void move(Float number, float step) {
        if (number != null) {
            amounts.setZero();
            component(axis < 0 ? 0 : plane ? axis == 0 ? 1 : 0 : axis, number);
            return;
        }
        if (held != null) {
            amounts.set(held);
            if (axis >= 0) {
                if (ownAxes) {
                    new Quaternion(own).conjugate().transform(amounts);
                }
                for (int i = 0; i < 3; i++) {
                    if (plane == (i == axis)) {
                        component(i, 0f);
                    }
                }
            }
            return;
        }
        if (axis >= 0 && !plane) {
            Vector3 along = unit(axis);
            Float from = along(along, view.ray(startX, startY));
            Float to = along(along, view.ray(x, y));
            if (from != null && to != null) {
                amounts.setZero();
                component(axis, snapped(to - from, step));
            }
            return;
        }
        Plane in = new Plane(axis >= 0 ? unit(axis) : new Vector3(view.direction()), pivot);
        Vector3 from = new Vector3();
        Vector3 to = new Vector3();
        if (!Intersector.intersectRayPlane(view.ray(startX, startY), in, from)
                || !Intersector.intersectRayPlane(view.ray(x, y), in, to) || to.dst(pivot) > FURTHEST) {
            return;
        }
        to.sub(from);
        if (axis >= 0 && ownAxes) {
            new Quaternion(own).conjugate().transform(to);
        }
        amounts.set(axis == 0 ? 0f : snapped(to.x, step), axis == 1 ? 0f : snapped(to.y, step),
                axis == 2 ? 0f : snapped(to.z, step));
    }

    private void component(int which, float value) {
        amounts.set(which == 0 ? value : amounts.x, which == 1 ? value : amounts.y, which == 2 ? value : amounts.z);
    }

    /** How far along the line through the pivot the ray passes it; null when it does not say. */
    private Float along(Vector3 line, Ray ray) {
        Vector3 between = new Vector3(pivot).sub(ray.origin);
        float b = line.dot(ray.direction);
        float parallel = 1f - b * b;
        if (parallel < 1e-4f) {
            return null;
        }
        float s = (b * between.dot(ray.direction) - between.dot(line)) / parallel;
        float t = between.dot(ray.direction) + s * b;
        return t <= 0f || Math.abs(s) > FURTHEST ? null : s;
    }

    private Vector3 unit(int which) {
        Vector3 out = new Vector3(which == 0 ? 1f : 0f, which == 1 ? 1f : 0f, which == 2 ? 1f : 0f);
        return ownAxes ? own.transform(out) : out;
    }

    /** Counterclockwise as seen on the screen, whose Y goes down. */
    private double angle() {
        Vector2 middle = view.onScreen(pivot);
        return Math.atan2(middle.y - y, x - middle.x);
    }

    private static float snapped(float value, float step) {
        return step <= 0f ? value : (float) (Math.round(value / (double) step) * (double) step);
    }

    /** The typed number, or null. */
    private Float number() {
        if (typed.isEmpty() || typed.toString().equals(".")) {
            return null;
        }
        float value = Float.parseFloat(typed.toString());
        return minus ? -value : value;
    }

    /** Such as {@code Move Y 1.50 m}, as {@link #change} left it. */
    String text() {
        String along = axis < 0 ? "" : (ownAxes ? "own " : "")
                + (plane && kind != Kind.ROTATE ? "XYZ".replace(NAMES[axis], "") : NAMES[axis]);
        String number = typed.isEmpty() && !minus ? null : "[" + (minus ? "-" : "") + typed + "]";
        String unit = switch (kind) {
            case MOVE -> " m";
            case ROTATE -> " deg";
            case SCALE -> "";
        };
        String value;
        if (number != null) {
            value = number;
        } else if (kind == Kind.ROTATE) {
            value = String.format(Locale.ROOT, "%.1f", amount);
        } else if (kind == Kind.SCALE) {
            value = String.format(Locale.ROOT, "%.3f", amount);
        } else if (axis >= 0 && !plane) {
            value = String.format(Locale.ROOT, "%.2f", axis == 0 ? amounts.x : axis == 1 ? amounts.y : amounts.z);
        } else {
            value = String.format(Locale.ROOT, "X %.2f  Y %.2f  Z %.2f", amounts.x, amounts.y, amounts.z);
            return kind.word + (along.isEmpty() ? "" : " in " + along) + "  " + value + unit;
        }
        return kind.word + (along.isEmpty() ? "" : " " + along) + " " + value + unit;
    }
}
