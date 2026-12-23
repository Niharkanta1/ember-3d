package dev.ember3d.kit.selection;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.camera.CameraGround;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Gestures;
import dev.ember3d.input.Input;
import java.util.Objects;

/**
 * Selects and orders by mouse or by fingers (F3-145). Call {@link #update} once a frame.
 *
 * <p>With the mouse, the left button clicks and draws frames, and {@link #orderAction} orders. With {@link #touch}, a
 * tap on a unit of one's own selects it and any other tap orders the selected; a long press and a drag draw a frame,
 * and one finger without a long press is left to the camera. A second quick click selects all of the kind in view.
 */
@PublicApi
public final class SelectionControls {

    /** The action that orders, such as one on the right mouse button; null for none. */
    public String orderAction = "order";
    /** While held, clicks add to the selection and orders wait behind others; null for none. */
    public String addAction = "add";
    /** Fingers instead of a mouse. */
    public boolean touch;
    /** Metres that a finger may miss a unit by. */
    public float fingerSlack = 0.5f;
    /** Off while something else uses clicks, such as placing a building. */
    public boolean enabled = true;

    private final World world;
    private final Input input;
    private final PerspectiveCamera camera;
    private final Selection selection;
    private final Orders orders;
    private final Gestures gestures;
    private final Ray ray = new Ray();
    private final Vector2 from = new Vector2();
    private final Vector2 to = new Vector2();
    private final Vector3 place = new Vector3();
    private final Rectangle frame = new Rectangle();
    private CameraGround ground;
    private String armed;
    private boolean framing;
    private Order last;
    private int lastTarget = World.NONE;

    public SelectionControls(World world, Input input, Time time, PerspectiveCamera camera, Selection selection,
            Orders orders) {
        this.world = Objects.requireNonNull(world, "world");
        this.input = Objects.requireNonNull(input, "input");
        this.camera = Objects.requireNonNull(camera, "camera");
        this.selection = Objects.requireNonNull(selection, "selection");
        this.orders = Objects.requireNonNull(orders, "orders");
        gestures = new Gestures(input, time);
    }

    /** The ground that orders go to; null (the default) for the plane at height 0. */
    public SelectionControls setGround(CameraGround ground) {
        this.ground = ground;
        return this;
    }

    /** The next click gives this order, for the buttons of the screen: attack-move, patrol. Null takes it back. */
    public void arm(String order) {
        armed = order;
    }

    /** The order the next click gives, or null. */
    public String armed() {
        return armed;
    }

    /** The frame being drawn, in shares of the window, y down; null while there is none. */
    public Rectangle frame() {
        return framing ? frame : null;
    }

    /** The last order given by a click, for the mark on the ground; null before the first. */
    public Order lastOrder() {
        return last;
    }

    /** What that order was given to, or {@code World.NONE}. */
    public int lastTarget() {
        return lastTarget;
    }

    /** Reads mouse or fingers of this frame. */
    public void update() {
        gestures.update();
        framing = false;
        if (!enabled) {
            return;
        }
        boolean add = addAction != null && input.pressed(addAction);
        if (gestures.dragging(from, to) && (!touch || gestures.dragHeld())) {
            framing = true;
            frame(from, to);
        } else if (gestures.dropped(from, to) && (!touch || gestures.dragHeld())) {
            frame(from, to);
            selection.frame(camera, frame, add);
        } else if (gestures.tapped(to)) {
            tap(add);
        }
        if (!touch && orderAction != null && input.justPressed(orderAction)) {
            if (armed != null) {
                armed = null;
            } else {
                input.pointerScreen(to);
                order(to, add);
            }
        }
    }

    private void tap(boolean add) {
        if (armed != null) {
            order(to, add);
            return;
        }
        float slack = touch ? fingerSlack : 0f;
        input.pointerRay(ray);
        if (gestures.doubleTapped() && selection.clickKind(ray, camera, add, slack) > 0) {
            return;
        }
        if (!touch || selection.size() == 0 || own(selection.pick(ray, slack))) {
            selection.click(ray, add, slack);
        } else {
            order(to, add);
        }
    }

    private boolean own(int e) {
        if (e == World.NONE) {
            return false;
        }
        dev.ember3d.kit.common.Team team = world.get(e, dev.ember3d.kit.common.Team.class);
        return (team == null ? 0 : team.id) == selection.team();
    }

    private void order(Vector2 at, boolean queue) {
        if (selection.size() == 0) {
            armed = null;
            return;
        }
        input.pointerRay(ray);
        int target = selection.pick(ray, touch ? fingerSlack : 0f);
        if (!groundUnder(ray, ground, place)) {
            if (target == World.NONE) {
                return;   // the sky
            }
            world.transforms().getWorldPosition(target, place);
        }
        Order order = orders.meaning(selection, target, place);
        if (armed != null) {
            EntityRef ref = order.target();
            order = ref != null && armed.equals(Order.ATTACK) ? Order.to(armed, ref, order.x(), order.z())
                    : Order.at(armed, place.x, place.z);
            armed = null;
        }
        last = order;
        lastTarget = order.target() == null ? World.NONE : target;
        orders.give(selection.units(), order, queue);
    }

    /** Writes where the ray meets the ground; false for the sky. */
    public static boolean groundUnder(Ray ray, CameraGround ground, Vector3 out) {
        Vector3 o = ray.origin;
        Vector3 d = ray.direction;
        if (ground == null) {
            if (d.y > -1e-4f) {
                return false;
            }
            out.set(d).scl(-o.y / d.y).add(o);
            return true;
        }
        float before = 0f;
        for (float t = 0f; t < 400f; t += 0.5f) {
            if (o.y + d.y * t <= ground.heightAt(o.x + d.x * t, o.z + d.z * t)) {
                float low = before;
                float high = t;
                for (int i = 0; i < 10; i++) {
                    float m = (low + high) / 2f;
                    if (o.y + d.y * m <= ground.heightAt(o.x + d.x * m, o.z + d.z * m)) {
                        high = m;
                    } else {
                        low = m;
                    }
                }
                out.set(d).scl(high).add(o);
                return true;
            }
            before = t;
        }
        return false;
    }

    private void frame(Vector2 a, Vector2 b) {
        float w = Gdx.graphics == null ? camera.viewportWidth : Gdx.graphics.getWidth();
        float h = Gdx.graphics == null ? camera.viewportHeight : Gdx.graphics.getHeight();
        frame.set(Math.min(a.x, b.x) / w, Math.min(a.y, b.y) / h, Math.abs(a.x - b.x) / w, Math.abs(a.y - b.y) / h);
    }
}
