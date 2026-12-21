package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.ui.Ui;

/**
 * Picks workers and sends them where one taps (F3-101): a tap on a worker picks it alone, one elsewhere sends the
 * picked ones there, and dragging with the mouse picks all inside. The ways of the picked ones lie on the ground.
 */
final class AgentPicker {

    /** Metres around a worker's middle that a tap still means it. */
    private static final float ON_WORKER = 0.9f;
    /** Pixels of movement that make a tap a drag, as a share of the screen's height. */
    private static final float DRAG = 0.02f;
    /** Between the points of a group's workers, metres. */
    private static final float APART = 1.1f;
    /** Seconds between two looks at the ways shown. */
    private static final float SHOW_EVERY = 0.25f;

    private final World world;
    private final TowerLevel tower;
    private final IntArray workers;
    private final IntArray picked = new IntArray();
    private final NavQuery query;
    private final NavFilter filter = TowerLevel.prices(new NavFilter());
    private final NavPoint point = new NavPoint();
    private final NavMeshPath path = new NavMeshPath();
    private final WayMarks marks;
    private final Ray ray = new Ray();
    private final Vector3 to = new Vector3();
    private final Vector3 at = new Vector3();
    private final Vector2 screen = new Vector2();
    private final Vector2 corner = new Vector2();
    private final Vector2 down = new Vector2();
    private final Vector3 circle = new Vector3();
    private boolean pressed;
    private int pointer;
    private boolean dragging;
    private float show;
    private Image frame;

    AgentPicker(World world, TowerLevel tower, IntArray workers) {
        this.world = world;
        this.tower = tower;
        this.workers = workers;
        picked.addAll(workers);
        query = new NavQuery(tower.mesh);
        marks = new WayMarks(world, tower.floors);
    }

    /** Workers picked now. */
    int count() {
        return picked.size;
    }

    NavMesh mesh() {
        return tower.mesh;
    }

    /** Sends the picked ones to a point, side by side around it. False if there is no mesh near. */
    boolean send(Vector3 where) {
        boolean sent = false;
        for (int i = 0; i < picked.size; i++) {
            float angle = i == 0 ? 0f : (i - 1) * 360f / Math.max(1, picked.size - 1);
            float off = i == 0 ? 0f : APART;
            to.set(where).add(off * MathUtils.sinDeg(angle), 0f, off * MathUtils.cosDeg(angle));
            if (query.nearest(to, filter, point)) {
                world.get(picked.get(i), Walker.class).goTo(to.set(point.position));
                sent = true;
            }
        }
        show = 0f;
        return sent;
    }

    void pickAll() {
        picked.clear();
        picked.addAll(workers);
        show = 0f;
    }

    /** Each frame: reads taps and lays the ways. */
    void update(Input input, Camera camera, Ui ui, float width, float height, float delta) {
        if (input != null) {
            read(input, camera, ui, width, height);
        }
        show -= delta;
        if (show <= 0f) {
            show = SHOW_EVERY;
            layWays();
        }
    }

    private void layWays() {
        marks.begin();
        for (int i = 0; i < picked.size; i++) {
            Walker w = world.get(picked.get(i), Walker.class);
            if (w.active && w.state != Walker.State.ARRIVED
                    && query.findPath(world.get(picked.get(i), Transform.class).position, w.target, filter, path)) {
                marks.lay(path);
            }
        }
        marks.end();
    }

    private void read(Input input, Camera camera, Ui ui, float width, float height) {
        for (int p = 0; p < input.maxPointers() && !pressed; p++) {
            if (input.pointerJustDown(p)) {
                input.pointerScreen(p, down);
                if (!onControl(input, down)) {
                    pressed = true;
                    pointer = p;
                    dragging = false;
                }
            }
        }
        if (!pressed) {
            return;
        }
        input.pointerScreen(pointer, screen);
        dragging |= screen.dst(down) > DRAG * height;
        boolean touch = input.touchControlsActive();
        if (dragging && !touch) {
            showFrame(ui);
        }
        if (input.pointerDown(pointer)) {
            return;
        }
        pressed = false;
        if (frame != null) {
            frame.setVisible(false);
        }
        if (!dragging) {
            tap(input.pointerRay(pointer, ray), camera);
        } else if (!touch) {
            pickInside(camera, width, height);
        }
    }

    /** Whether a finger is on the joystick or a button. */
    private boolean onControl(Input input, Vector2 finger) {
        if (!input.touchControlsActive()) {
            return false;
        }
        for (String name : input.touchControlNames()) {
            if (input.touchControlCircle(name, circle)
                    && Vector2.dst(finger.x, finger.y, circle.x, circle.y) < circle.z * 1.6f) {
                return true;
            }
        }
        return false;
    }

    private void tap(Ray ray, Camera camera) {
        int best = World.NONE;
        float away = ON_WORKER;
        for (int i = 0; i < workers.size; i++) {
            at.set(world.get(workers.get(i), Transform.class).position).add(0f, 0.9f, 0f);
            float along = to.set(at).sub(ray.origin).dot(ray.direction);
            float off = to.set(ray.direction).scl(along).add(ray.origin).dst(at);
            if (off < away) {
                away = off;
                best = workers.get(i);
            }
        }
        if (best != World.NONE) {
            picked.clear();
            picked.add(best);
            show = 0f;
        } else if (tower.floors.pick(ray, camera.far, at)) {
            send(new Vector3(at));
        }
    }

    private void pickInside(Camera camera, float width, float height) {
        picked.clear();
        for (int i = 0; i < workers.size; i++) {
            at.set(world.get(workers.get(i), Transform.class).position).add(0f, 0.9f, 0f);
            at.prj(camera.combined);
            float x = (at.x + 1f) / 2f * width;
            float y = (1f - at.y) / 2f * height;
            if (x >= Math.min(down.x, screen.x) && x <= Math.max(down.x, screen.x)
                    && y >= Math.min(down.y, screen.y) && y <= Math.max(down.y, screen.y)) {
                picked.add(workers.get(i));
            }
        }
        if (picked.size == 0) {
            picked.addAll(workers);
        }
        show = 0f;
    }

    private void showFrame(Ui ui) {
        if (frame == null) {
            frame = new Image(ui.skin().getDrawable("panel"));
            frame.setTouchable(Touchable.disabled);
            frame.getColor().a = 0.35f;
            ui.stage().addActor(frame);
        }
        ui.stage().screenToStageCoordinates(corner.set(down));
        float x = corner.x;
        float y = corner.y;
        ui.stage().screenToStageCoordinates(corner.set(screen));
        frame.setVisible(true);
        frame.setBounds(Math.min(x, corner.x), Math.min(y, corner.y), Math.abs(x - corner.x), Math.abs(y - corner.y));
    }
}
