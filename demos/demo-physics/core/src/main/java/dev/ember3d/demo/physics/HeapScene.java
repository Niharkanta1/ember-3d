package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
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
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import java.util.Arrays;
import java.util.Locale;

/**
 * 200 crates, balls and barrels fall on uneven ground and come to rest (F3-060). A click or tap throws a small heavy
 * ball; "Again" (R) starts over, "Measure" times the same heap without drawing. The caption shows how many bodies are
 * awake and what a physics step takes.
 */
final class HeapScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final int BODIES = 200;
    private static final int MAX_THROWN = 60;
    private static final float THROW_SPEED = 25f;
    /** Cells of one metre along each side of the ground; the model has the same. */
    private static final int CELLS = 24;
    private static final String[] PREFABS = {"prefab.crate", "prefab.ball", "prefab.barrel"};

    private final StepTimer timer = new StepTimer();
    private final IntArray heap = new IntArray();
    private final IntArray thrown = new IntArray();
    private final Ray ray = new Ray();
    private Physics physics;
    private Label caption;
    private float seconds;
    private int shown;
    private float falling;
    private String measured = "";

    @Override
    protected void enter(EngineContext context) {
        physics = new Physics(world(), context.assets());
        world().addSystem(new StepTimer.Start(world(), timer));
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new StepTimer.Stop(world(), timer));
        addLightAndCamera(context);
        addGround();
        addCaption();
        drop();
        context.renderer().materials().warmUp(world());
    }

    private void addLightAndCamera(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.45f;
        int sun = world().create();
        Transform t = world().add(sun, new Transform());
        t.position.set(8f, 16f, 10f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 3f;
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.distance = 18f;
        orbit.pitch = 30f;
        orbit.focus.set(0f, 1f, 0f);
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
    }

    /** The ground's collision mesh from a function, as a game with generated land makes it. */
    private void addGround() {
        int entity = world().create();
        world().add(entity, new Transform());
        world().add(entity, new Model()).asset = "model.ground";
        world().add(entity, ground());
    }

    private static RigidBody ground() {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.MESH;
        int side = CELLS + 1;
        body.vertices = new float[side * side * 3];
        body.indices = new int[CELLS * CELLS * 6];
        int v = 0;
        int n = 0;
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                float x = i - CELLS / 2f;
                float z = j - CELLS / 2f;
                body.vertices[v++] = x;
                body.vertices[v++] = height(x, z);
                body.vertices[v++] = z;
                if (i < CELLS && j < CELLS) {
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
        ui().root().add(button("Again", this::drop)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        ui().root().add(button("Measure", this::measure)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    private TextButton button(String text, Runnable action) {
        TextButton button = new TextButton(text, ui().skin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    /** Takes every body away and drops the heap again. */
    private void drop() {
        clear(heap);
        clear(thrown);
        spawnHeap(world(), heap);
        seconds = 0f;
        shown = 0;
        falling = 0f;
        timer.finish();
    }

    private void spawnHeap(World target, IntArray out) {
        RandomXS128 random = new RandomXS128(302L);
        for (int i = 0; i < BODIES; i++) {
            float x = (i % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            float z = (i / 5 % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            out.add(context().prefabs().spawn(target, PREFABS[i % PREFABS.length], x, 2f + (i / 25) * 1.1f, z));
        }
    }

    /**
     * The same heap in a world of its own, stepped for 25 s of its time without drawing in between, so the processor
     * runs at full speed: a game with time to spare gets a slower one, and its times say little. The second run counts.
     */
    private void measure() {
        long[] time = new long[1500];
        int awake = 0;
        for (int run = 0; run < 2; run++) {
            World lab = new World(false);
            Physics bodies = new Physics(lab, context().assets());
            int ground = lab.create();
            lab.add(ground, new Transform());
            lab.add(ground, ground());
            spawnHeap(lab, new IntArray());
            bodies.step(0f);
            for (int i = 0; i < time.length; i++) {
                long start = System.nanoTime();
                bodies.step(1f / 60f);
                time[i] = System.nanoTime() - start;
            }
            awake = bodies.awakeCount();
            bodies.dispose();
        }
        measured = String.format(Locale.ROOT,
                "Measured: falling %.2f ms median, %.2f p95   |   after 25 s %.3f ms, %d awake",
                percentile(time, 0, 120, 50), percentile(time, 0, 120, 95), percentile(time, 1440, 1500, 50), awake);
        LOG.info(measured);
    }

    private static float percentile(long[] time, int from, int to, int percent) {
        long[] part = Arrays.copyOfRange(time, from, to);
        Arrays.sort(part);
        return part[(part.length - 1) * percent / 100] / 1e6f;
    }

    private void clear(IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            world().destroy(entities.get(i));
        }
        entities.clear();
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

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("throw")) {
            throwBall();
        }
        if (context().input().justPressed("reset")) {
            drop();
        }
        seconds += delta;
        if (MathUtils.floor(seconds) > shown) {   // once a second
            shown = MathUtils.floor(seconds);
            timer.finish();
            if (shown == 2) {
                falling = timer.average();   // the second in which most bodies fall and land
            }
            String text = String.format(Locale.ROOT,
                    "Click or tap: throw   |   %d s   %d bodies   %d awake   step %.2f ms   (falling %.2f ms)",
                    shown, physics.bodyCount(), physics.awakeCount(), timer.average(), falling);
            caption.setText(measured.isEmpty() ? text : text + "\n" + measured);
            if (shown % 5 == 0) {
                LOG.info(text);
            }
        }
    }
}
