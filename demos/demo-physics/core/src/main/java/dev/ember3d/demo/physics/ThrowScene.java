package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.BodiesHit;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.PointLight;
import java.util.Arrays;
import java.util.Locale;

/**
 * What the demo's scenes share: a click or tap throws a small heavy ball; "Again" (R) starts over, "Blast" (B) pushes
 * things away from the middle, "Measure" times the scene's bodies without drawing, and a button (L) changes to the
 * next scene. The caption shows how many bodies are awake and what a physics step takes, how many are in the scene's
 * zone and how hard a thrown ball last hit something (F3-061).
 */
abstract class ThrowScene extends Scene {

    static final int ALL = ~0;

    private static final Log LOG = Log.get("demo");
    private static final int MAX_THROWN = 60;
    private static final float THROW_SPEED = 25f;
    /** The blast: where, how far, and the speed it gives close by, in m/s. */
    private static final Vector3 HEART = new Vector3(0f, 0.8f, 0f);
    private static final float BLAST_RANGE = 4f;
    private static final float BLAST_SPEED = 12f;
    private static final float FLASH_SECONDS = 0.2f;

    final StepTimer timer = new StepTimer();
    Physics physics;
    OrbitCamera orbit;
    /** The sun of scenes without an environment. */
    int sun;

    private final IntArray thrown = new IntArray();
    private final Ray ray = new Ray();
    private final IntArray found = new IntArray();
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();
    private int flash;
    private float flashLeft;
    private float lastHit;
    private int blasted = -1;
    private Label caption;
    private float seconds;
    private int shown;
    private String measured = "";

    /** Makes what stays, also after "Again". */
    abstract void build(EngineContext context);

    /** Takes the scene's bodies away and makes them again. */
    abstract void restart();

    /** The entity whose zone the caption shows. */
    abstract int zone();

    /** The line of the caption that only this scene has; called once a second, {@code second} after the start. */
    abstract String status(int second);

    /** Times the scene's bodies in a world of their own; the lines for the caption. */
    abstract String measure();

    abstract Scene other();

    abstract String otherName();

    /** Systems that move bodies before the physics does. */
    void addSystems(EngineContext context) {
        // None.
    }

    /** Buttons that only this scene has. */
    void addButtons(Table row) {
        // None.
    }

    /** Once a frame, for the scene's own keys. */
    void control() {
        // None.
    }

    @Override
    protected final void enter(EngineContext context) {
        physics = new Physics(world(), context.assets(), context.events());
        world().addSystem(new StepTimer.Start(world(), timer));
        addSystems(context);
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new StepTimer.Stop(world(), timer));
        addLightAndCamera(context);
        build(context);
        addFlash(context);
        addCaption();
        again();
        context.renderer().materials().warmUp(world());
    }

    private void addLightAndCamera(EngineContext context) {
        context.renderer().environment().show(null);   // the yard's map names one
        context.renderer().lighting().ambientIntensity = 0.45f;
        sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(8f, 16f, 10f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 3f;
        orbit = world().add(world().create(), new OrbitCamera());
        orbit.distance = 18f;
        orbit.pitch = 30f;
        orbit.focus.set(0f, 1f, 0f);
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
    }

    /** A light that shines for a moment where a thrown ball hits something. */
    private void addFlash(EngineContext context) {
        flash = world().create();
        world().add(flash, new Transform());
        PointLight light = world().add(flash, new PointLight());
        light.color.set(1f, 0.8f, 0.4f, 1f);
        light.intensity = 0f;
        light.range = 3f;
        context.events().on(BodiesHit.class, h -> {
            if (thrown.contains(h.a())) {   // not those of the heap that is measured
                lastHit = h.speed();
                flashLeft = FLASH_SECONDS;
                world().get(flash, Transform.class).teleport(h.x() + h.normalX() * 0.3f, h.y() + h.normalY() * 0.3f,
                        h.z() + h.normalZ() * 0.3f);
            }
        });
    }

    /** Pushes what is near the middle, less with distance, if nothing stands between. */
    private void blast() {
        blasted = 0;
        // A ray that starts in a body finds that body only, so it must look past the one the blast is in.
        int at = physics.overlapSphere(HEART, 0.01f, ALL, found) > 0 ? found.get(0) : World.NONE;
        physics.overlapSphere(HEART, BLAST_RANGE, ALL, found);
        for (int i = 0; i < found.size; i++) {
            int entity = found.get(i);
            RigidBody body = world().get(entity, RigidBody.class);
            if (body == null || body.type != RigidBody.Type.DYNAMIC) {
                continue;   // a character has no RigidBody
            }
            way.set(world().get(entity, Transform.class).position).sub(HEART);
            float distance = way.len();
            if (entity != at && !(physics.raycast(HEART, way, distance, ALL, at, hit) && hit.entity == entity)) {
                continue;
            }
            float push = physics.getMass(entity) * BLAST_SPEED * Math.max(0f, 1f - distance / BLAST_RANGE);
            way.nor().add(0f, 0.6f, 0f).nor().scl(push);
            physics.addImpulse(entity, way.x, way.y, way.z);
            blasted++;
        }
    }

    /** A ground of hills as a mesh, so many cells of one metre along each side. */
    static RigidBody ground(int cells) {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.MESH;
        int side = cells + 1;
        body.vertices = new float[side * side * 3];
        body.indices = new int[cells * cells * 6];
        int v = 0;
        int n = 0;
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                float x = i - cells / 2f;
                float z = j - cells / 2f;
                body.vertices[v++] = x;
                body.vertices[v++] = height(x, z);
                body.vertices[v++] = z;
                if (i < cells && j < cells) {
                    int a = i * side + j;
                    body.indices[n++] = a;
                    body.indices[n++] = a + 1;
                    body.indices[n++] = a + side + 1;
                    body.indices[n++] = a;
                    body.indices[n++] = a + side + 1;
                    body.indices[n++] = a + side;
                }
            }
        }
        return body;
    }

    static float height(float x, float z) {
        return 0.35f * (float) Math.sin(x * 0.6f) * (float) Math.cos(z * 0.5f);
    }

    private void addCaption() {
        caption = new Label("", ui().skin());
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        ui().root().bottom().add(panel).padBottom(ui().dp(12f));
        addButtons(ui().root());
        ui().root().add(button(otherName(), this::change)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        ui().root().add(button("Again", this::again)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        ui().root().add(button("Blast", this::blast)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        ui().root().add(button("Measure", this::runMeasure)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    final TextButton button(String text, Runnable action) {
        TextButton button = new TextButton(text, ui().skin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    private void change() {
        context().scenes().replace(other());
    }

    private void again() {
        clear(thrown);
        restart();
        seconds = 0f;
        shown = 0;
        timer.finish();
    }

    private void runMeasure() {
        measured = measure();
        LOG.info(measured);
    }

    /** Throws a ball from the camera at what is under the pointer. */
    private void throwBall() {
        context().input().pointerRay(ray);
        int ball = context().prefabs().spawn(world(), "prefab.thrown", ray.origin.x + ray.direction.x,
                ray.origin.y + ray.direction.y, ray.origin.z + ray.direction.z);
        world().get(ball, RigidBody.class).startVelocity.set(ray.direction).scl(THROW_SPEED);
        thrown.add(ball);
        if (thrown.size > MAX_THROWN) {
            world().destroy(thrown.removeIndex(0));
        }
    }

    final void clear(IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            world().destroy(entities.get(i));
        }
        entities.clear();
    }

    static float percentile(long[] time, int from, int to, int percent) {
        long[] part = Arrays.copyOfRange(time, from, to);
        Arrays.sort(part);
        return part[(part.length - 1) * percent / 100] / 1e6f;
    }

    @Override
    protected final void update(float delta) {
        if (context().input().justPressed("throw")) {
            throwBall();
        }
        if (context().input().justPressed("reset")) {
            again();
        }
        if (context().input().justPressed("blast")) {
            blast();
        }
        control();
        if (context().input().justPressed("change")) {
            change();
            return;
        }
        flashLeft = Math.max(0f, flashLeft - delta);
        world().get(flash, PointLight.class).intensity = 8f * flashLeft / FLASH_SECONDS;
        seconds += delta;
        if (MathUtils.floor(seconds) > shown) {   // once a second
            shown = MathUtils.floor(seconds);
            timer.finish();
            String text = String.format(Locale.ROOT,
                    "Click or tap: throw   |   %d s   %d bodies   %d awake   step %.2f ms\n"
                            + "in the zone: %d   |   last hit: %.1f m/s%s\n%s",
                    shown, physics.bodyCount(), physics.awakeCount(), timer.average(),
                    zone() == World.NONE ? 0 : physics.inside(zone(), found), lastHit,
                    blasted < 0 ? "" : "   |   blast pushed " + blasted, status(shown));
            caption.setText(measured.isEmpty() ? text : text + "\n" + measured);
            if (shown % 5 == 0) {
                LOG.info(text);
            }
        }
    }
}
