package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.editor.TransformTool.Kind;
import imgui.ImDrawList;
import imgui.ImGui;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * What takes the pointer and the keys for itself until it is done (F3-107): moving, turning and scaling with G, R and
 * S, the selection box, flying, and the ruler. The editor starts them and is told what they do.
 */
final class SceneTools implements TransformTool.View {

    enum Mode { NONE, TRANSFORM, BOX, FLY, MEASURE }

    /**
     * What is transformed, as it was at first.
     *
     * @param pivot the middle of all
     * @param own the turn of the main thing
     * @param place where the main thing is; it comes to stand on surfaces
     */
    record Start(Vector3 pivot, Quaternion own, Vector3 place) {
    }

    /** The editor's side. */
    interface Things {
        void change(Kind kind, PoseChange change);

        /** @param keep false puts everything back */
        void end(boolean keep);

        void take(BoxSelect box, boolean add, boolean remove);

        SurfacePick surfaces();

        boolean isMoved(int entity);

        /** Whether an entity can be stood on and measured. */
        boolean isShown(int entity);

        /**
         * What finds places for the moved things as they are now (F3-169), or null where that is not known.
         *
         * @param at where the main one is
         * @param own its turn
         */
        Placer placer(Vector3 at, Quaternion own);
    }

    /** The settings of the toolbar. */
    static final class Settings {
        final CollideSettings collide;
        boolean snapping;
        /** Snap to the surface under the pointer, not in steps. */
        boolean surfaces;
        /** Things on surfaces lean as those do. */
        boolean slopes;
        /** Several things turn and scale each round itself, not round their middle. */
        boolean each;
        final float[] moveStep = {0.5f};
        final float[] turnStep = {15f};
        final float[] scaleStep = {0.1f};

        Settings(CollideSettings collide) {
            this.collide = collide;
        }

        /** How a thing is placed now; with Alt held it goes through others. */
        Placer.Options placing(float step) {
            return new Placer.Options(step, collide.distance[0], alt(), slopes, collide.turnToWall);
        }

        /** The step for a kind of change, 0 for none. @param turnedRound Ctrl is held */
        float step(Kind kind, boolean turnedRound) {
            return snapping == turnedRound ? 0f
                    : (kind == Kind.MOVE ? moveStep : kind == Kind.ROTATE ? turnStep : scaleStep)[0];
        }
    }

    private static final float CORNER_PIXELS = 40f;
    private static final float LOOK_DEGREES_PER_PIXEL = 0.2f;
    private static final Color RULER = new Color(1f, 0.9f, 0.3f, 1f);
    private static final Color CORNER = new Color(1f, 0.4f, 1f, 1f);
    private static final int[][] DIGITS = {{Input.Keys.NUM_0, Input.Keys.NUMPAD_0}, {Input.Keys.NUM_1,
        Input.Keys.NUMPAD_1}, {Input.Keys.NUM_2, Input.Keys.NUMPAD_2}, {Input.Keys.NUM_3, Input.Keys.NUMPAD_3},
        {Input.Keys.NUM_4, Input.Keys.NUMPAD_4}, {Input.Keys.NUM_5, Input.Keys.NUMPAD_5}, {Input.Keys.NUM_6,
        Input.Keys.NUMPAD_6}, {Input.Keys.NUM_7, Input.Keys.NUMPAD_7}, {Input.Keys.NUM_8, Input.Keys.NUMPAD_8},
        {Input.Keys.NUM_9, Input.Keys.NUMPAD_9}};

    private final PerspectiveCamera camera;
    private final ViewArea area;
    private final FlyCamera fly;
    private final Settings settings;
    private final Things things;

    private Mode mode = Mode.NONE;
    private TransformTool transform;
    private Start start;
    private Placer placer;   // null while things go through each other
    private PoseChange last;
    private Vector3 heldCorner;   // of the moved things as they were at first, while V is held
    private Vector3 targetCorner;
    private float x;
    private float y;
    private float pressedX;
    private float pressedY;
    private boolean pressed;
    private boolean waitForRelease;   // the right button ended something and must not fly now
    private final FlyCamera before = new FlyCamera();
    private Vector3 from;
    private Vector3 to;
    private boolean measured;

    SceneTools(PerspectiveCamera camera, ViewArea area, FlyCamera fly, Settings settings, Things things) {
        this.camera = camera;
        this.area = area;
        this.fly = fly;
        this.settings = settings;
        this.things = things;
    }

    Mode mode() {
        return mode;
    }

    boolean isActive() {
        return mode != Mode.NONE;
    }

    /** Whether the right button may fly. */
    boolean freeToFly() {
        waitForRelease &= Gdx.input.isButtonPressed(Input.Buttons.RIGHT);
        return mode == Mode.NONE && !waitForRelease;
    }

    // ---- Starting ----

    /** @param start null when nothing can be changed */
    void transform(Kind kind, Start start) {
        if (start == null) {
            return;
        }
        followPointer();
        mode = Mode.TRANSFORM;
        this.start = start;
        last = null;
        heldCorner = null;
        targetCorner = null;
        placer = settings.collide.on ? things.placer(start.place(), start.own()) : null;
        transform = new TransformTool(kind, start.pivot(), start.own(), settings.each, this, x, y);
    }

    /** Binds the move that has begun to the things' own axis. */
    void along(int axis) {
        if (mode == Mode.TRANSFORM) {
            transform.axis(axis, false);
            transform.axis(axis, false);   // the second time means the own one
        }
    }

    void box() {
        followPointer();
        mode = Mode.BOX;
        pressed = false;
    }

    void fly() {
        before.set(fly);
        fly.setFlat(false);
        mode = Mode.FLY;
        Gdx.input.setCursorCatched(true);
    }

    void measure() {
        mode = Mode.MEASURE;
        from = null;
        to = null;
        measured = false;
    }

    /** Ends what is going on. @param keep what it has done */
    void end(boolean keep) {
        Mode was = mode;
        mode = Mode.NONE;
        if (was == Mode.TRANSFORM) {
            transform = null;
            placer = null;
            things.end(keep);
        } else if (was == Mode.FLY) {
            Gdx.input.setCursorCatched(false);
            if (!keep) {
                fly.set(before);
            }
        }
    }

    // ---- Each frame ----

    /** In the editor's update, before the camera is used. */
    void updateFlying(float seconds, float speed) {
        if (mode != Mode.FLY) {
            return;
        }
        fly.look(Gdx.input.getDeltaX() * LOOK_DEGREES_PER_PIXEL, -Gdx.input.getDeltaY() * LOOK_DEGREES_PER_PIXEL);
        fly.fly(held(Input.Keys.D, Input.Keys.A) * speed * seconds, held(Input.Keys.E, Input.Keys.Q) * speed * seconds,
                held(Input.Keys.W, Input.Keys.S) * speed * seconds);
    }

    /**
     * Between ImGui's new frame and its render.
     *
     * @return whether the pointer and keys of this frame were meant for this
     */
    boolean frame() {
        float oldX = x;
        float oldY = y;
        followPointer();
        if (mode == Mode.NONE) {
            return false;
        }
        boolean drop = pressed(Input.Keys.ESCAPE) || ImGui.isMouseClicked(1);
        boolean take = pressed(Input.Keys.ENTER) || pressed(Input.Keys.NUMPAD_ENTER);
        boolean click = ImGui.isMouseClicked(0);
        waitForRelease |= ImGui.isMouseClicked(1);
        switch (mode) {
            case TRANSFORM -> {
                if (drop) {
                    end(false);
                } else {
                    keys();
                    if (pressed(Input.Keys.END) && push()) {
                        end(true);
                        break;
                    }
                    transform.pointer(x - oldX, y - oldY, shift());
                    transformNow();
                    if (take || click) {
                        end(true);
                    } else {
                        label(transform.text());
                    }
                }
            }
            case BOX -> box(drop, click);
            case FLY -> {
                if (drop || take || click) {
                    end(!drop);
                }
            }
            case MEASURE -> measure(drop, click);
            default -> { }
        }
        return true;
    }

    private void keys() {
        int[] axes = {Input.Keys.X, Input.Keys.Y, Input.Keys.Z};
        for (int i = 0; i < 3; i++) {
            if (pressed(axes[i])) {
                transform.axis(i, shift());
                if (placer != null) {
                    placer.put(start.place());   // along the axis from where it was at first
                }
            }
        }
        for (int i = 0; i < DIGITS.length; i++) {
            if (pressed(DIGITS[i][0]) || pressed(DIGITS[i][1])) {
                transform.type((char) ('0' + i));
            }
        }
        if (pressed(Input.Keys.PERIOD) || pressed(Input.Keys.NUMPAD_DOT) || pressed(Input.Keys.COMMA)) {
            transform.type('.');
        }
        if (pressed(Input.Keys.MINUS) || pressed(Input.Keys.NUMPAD_SUBTRACT)) {
            transform.type('-');
        }
        if (pressed(Input.Keys.BACKSPACE)) {
            transform.untype();
        }
        Kind other = pressed(Input.Keys.G) ? Kind.MOVE : pressed(Input.Keys.R) ? Kind.ROTATE
                : pressed(Input.Keys.S) ? Kind.SCALE : null;
        if (other != null && other != transform.kind()) {   // the same things another way, from where they were
            transform = new TransformTool(other, start.pivot(), start.own(), settings.each, this, x, y);
            heldCorner = null;
            if (placer != null) {
                placer.put(start.place());
            }
        }
    }

    /** On along the axis to the next thing, to the side the pointer has gone; the nearer one when it has not. */
    private boolean push() {
        Placer.Track track = transform.track();
        if (transform.kind() != Kind.MOVE || track.axis() == null || track.plane()) {
            return false;
        }
        Vector3 moved = last == null ? new Vector3() : last.move();
        Vector3 at = new Vector3(start.place()).add(moved);
        Placer from = placer != null ? placer : things.placer(at, start.own());
        if (from == null || !from.hasShape()) {
            return false;
        }
        float gone = moved.dot(track.axis());
        Placer.Result there = from.push(new Vector3(track.axis()).scl(gone < 0f ? -1f : 1f), Math.abs(gone) < 0.01f);
        if (there != null) {
            last = moved(there);
            things.change(Kind.MOVE, last);
        }
        return there != null;
    }

    private PoseChange moved(Placer.Result to) {
        return new PoseChange(new Vector3(to.at()).sub(start.place()), to.turn(), new Vector3(1f, 1f, 1f),
                new Quaternion(), start.place(), false);
    }

    /** Where the things go that stop at others; null when the pointer or a typed number says it alone. */
    private PoseChange collide(float step) {
        if (placer == null || !settings.collide.on || !placer.hasShape()) {
            return null;
        }
        if (transform.isTyped()) {
            placer.put(new Vector3(start.place()).add(transform.change(0f).move()));
            return null;
        }
        Placer.Options options = settings.placing(step);
        SurfacePick.Hit hit = transform.isFree()
                ? things.surfaces().nearest(ray(transform.x(), transform.y()), this::canStandOn) : null;
        PoseChange change = moved(hit != null ? placer.rest(hit.point(), hit.normal(), options)
                : placer.move(new Vector3(start.place()).add(transform.change(step).move()), transform.track(),
                        options));
        transform.moveBy(change.move());
        transform.change(0f);   // for its text
        return change;
    }

    private void transformNow() {
        Kind kind = transform.kind();
        boolean snaps = settings.snapping != ctrl();
        float step = settings.step(kind, ctrl());
        transform.moveBy(null);
        PoseChange change = null;
        if (kind == Kind.MOVE && Gdx.input.isKeyPressed(Input.Keys.V)) {
            corners();
        } else {
            heldCorner = null;
            targetCorner = null;
            change = kind == Kind.MOVE ? collide(step) : null;
            if (change != null) {
                last = change;
                things.change(kind, last);
                return;
            }
            if (kind == Kind.MOVE && settings.surfaces && snaps && transform.isFree()) {
                change = ontoSurface();
            } else if (kind == Kind.MOVE && settings.surfaces) {
                step = 0f;
            }
        }
        last = change != null ? change : transform.change(targetCorner != null ? 0f : step);
        things.change(kind, last);
    }

    /** Puts the main thing onto the surface under the pointer; null when there is none. */
    private PoseChange ontoSurface() {
        SurfacePick.Hit hit = things.surfaces().nearest(ray(transform.x(), transform.y()), this::canStandOn);
        if (hit == null) {
            return null;
        }
        Vector3 by = new Vector3(hit.point()).sub(start.place());
        transform.moveBy(by);
        PoseChange change = transform.change(0f);
        if (!settings.slopes) {
            return change;
        }
        Vector3 up = start.own().transform(new Vector3(0f, 1f, 0f));
        Quaternion lean = new Quaternion().setFromCross(up, hit.normal());
        return new PoseChange(by, lean, change.factor(), change.axes(), start.place(), true);
    }

    /** With V held, the corner of the moved things that was nearest to the pointer comes to the corner near it now. */
    private void corners() {
        if (heldCorner == null) {
            heldCorner = things.surfaces().corner(things::isMoved, null, this, x, y, Float.MAX_VALUE);
            if (heldCorner == null) {
                return;
            }
            if (last != null) {
                heldCorner.sub(last.move());
            }
        }
        targetCorner = cornerAtPointer(e -> !things.isMoved(e) && things.isShown(e));
        if (targetCorner != null) {
            transform.moveBy(new Vector3(targetCorner).sub(heldCorner));
        }
    }

    private Vector3 cornerAtPointer(IntPredicate counts) {
        BoxSelect near = new BoxSelect(camera.combined, x - CORNER_PIXELS, y - CORNER_PIXELS, x + CORNER_PIXELS,
                y + CORNER_PIXELS, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        return things.surfaces().corner(counts, near, this, x, y, CORNER_PIXELS);
    }

    private boolean canStandOn(int entity) {
        return !things.isMoved(entity) && things.isShown(entity);
    }

    private void box(boolean drop, boolean click) {
        if (drop) {
            end(false);
            return;
        }
        if (click) {
            pressed = true;
            pressedX = x;
            pressedY = y;
        }
        ImDrawList list = ImGui.getForegroundDrawList();
        int white = ImGui.getColorU32(1f, 1f, 1f, 0.8f);
        if (!pressed) {
            float left = area.x();
            float top = area.y();
            list.addLine(left, top + y, left + area.width(), top + y, white & 0x60FFFFFF);
            list.addLine(left + x, top, left + x, top + area.height(), white & 0x60FFFFFF);
            label("Drag a box; Shift adds, Ctrl takes away");
            return;
        }
        list.addRect(area.x() + Math.min(x, pressedX), area.y() + Math.min(y, pressedY),
                area.x() + Math.max(x, pressedX), area.y() + Math.max(y, pressedY), white);
        if (!ImGui.isMouseDown(0)) {
            end(true);
            things.take(new BoxSelect(camera.combined, pressedX, pressedY, x, y, area.width(), area.height()),
                    shift(), ctrl());
        }
    }

    private void measure(boolean drop, boolean click) {
        if (drop) {
            end(false);
            return;
        }
        if (!measured) {
            Vector3 point = Gdx.input.isKeyPressed(Input.Keys.V) ? cornerAtPointer(things::isShown) : null;
            if (point == null) {
                SurfacePick.Hit hit = things.surfaces().nearest(ray(x, y), things::isShown);
                point = hit == null ? null : hit.point();
            }
            if (from == null) {
                to = point;
            } else if (point != null) {
                to = point;
            }
        }
        if (click && !area.pointerTaken() && to != null) {
            if (measured || from == null) {
                from = measured ? null : to;
                measured = false;
            } else {
                measured = true;
            }
        }
        label(from == null ? "Ruler: click where to begin; V finds corners, Esc ends" : length());
    }

    /** Such as {@code 3.61 m (X 2.00, Y 0.00, Z -3.00)}. */
    private String length() {
        return length(from, to);
    }

    static String length(Vector3 from, Vector3 to) {
        return String.format(Locale.ROOT, "%.2f m  (X %.2f, Y %.2f, Z %.2f)", from.dst(to), to.x - from.x,
                to.y - from.y, to.z - from.z);
    }

    /** What the ruler and the corners show in the world. */
    void shapes(DebugOverlay debug) {
        if (mode == Mode.MEASURE && to != null) {
            debug.cross(to.x, to.y, to.z, 0.2f, RULER);
            if (from != null) {
                debug.cross(from.x, from.y, from.z, 0.2f, RULER);
                debug.line(from.x, from.y, from.z, to.x, to.y, to.z, RULER);
            }
        }
        if (mode == Mode.TRANSFORM && targetCorner != null) {
            debug.cross(targetCorner.x, targetCorner.y, targetCorner.z, 0.2f, CORNER);
        }
    }

    /** A line of text at the view's lower left corner. */
    private void label(String text) {
        float size = ImGui.getFontSize();
        float left = area.x() + size * 0.6f;
        float top = area.y() + area.height() - size * 2f;
        ImDrawList list = ImGui.getForegroundDrawList();
        list.addRectFilled(left - size * 0.3f, top - size * 0.2f, left + ImGui.calcTextSizeX(text) + size * 0.3f,
                top + size * 1.2f, ImGui.getColorU32(0f, 0f, 0f, 0.7f));
        list.addText(left, top, ImGui.getColorU32(1f, 1f, 1f, 1f), text);
    }

    /** What the status line says while this has the keys. */
    String hint() {
        return switch (mode) {
            case TRANSFORM -> "X Y Z along an axis, with Shift without it; type a number; Ctrl steps, Shift finer"
                    + (transform.kind() == Kind.MOVE ? ", V corner to corner"
                    + (placer != null ? ", Alt goes through" : "") + ", End on to the next thing" : "")
                    + "; click or Enter takes, right click or Esc drops";
            case BOX -> "Drag a box round objects; Shift adds, Ctrl takes away, Esc ends";
            case FLY -> "The mouse looks, W A S D and Q E fly, Shift faster; click stays here, Esc goes back";
            case MEASURE -> "Click two points; Esc ends";
            case NONE -> "";
        };
    }

    // ---- The view ----

    @Override
    public Ray ray(float px, float py) {
        // libGDX counts from the lower edge of the whole window, of which the area may be a part.
        return new Ray().set(camera.getPickRay(px, py, 0f, Gdx.graphics.getHeight() - area.height(), area.width(),
                area.height()));
    }

    @Override
    public Vector2 onScreen(Vector3 point) {
        Vector3 p = camera.project(new Vector3(point), 0f, 0f, area.width(), area.height());
        return new Vector2(p.x, area.height() - p.y);
    }

    @Override
    public Vector3 direction() {
        return camera.direction;
    }

    /** ImGui's pointer, which has the right place for this frame, seen from the view's corner. */
    private void followPointer() {
        float px = ImGui.getMousePosX() - area.x();
        float py = ImGui.getMousePosY() - area.y();
        if (Math.abs(px) < 1e5f && Math.abs(py) < 1e5f) {   // else ImGui knows no pointer
            x = px;
            y = py;
        }
    }

    static boolean pressed(int key) {
        return Gdx.input.isKeyJustPressed(key);
    }

    static float held(int plus, int minus) {
        return (Gdx.input.isKeyPressed(plus) ? 1 : 0) - (Gdx.input.isKeyPressed(minus) ? 1 : 0);
    }

    static boolean ctrl() {
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
    }

    static boolean alt() {
        return Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT);
    }

    static boolean shift() {
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }
}
