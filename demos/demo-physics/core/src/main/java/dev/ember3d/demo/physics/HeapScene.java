package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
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
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import java.util.Arrays;
import java.util.Locale;

/**
 * 200 crates, balls and barrels fall on uneven ground and come to rest (F3-060). A click or tap throws a small heavy
 * ball; "Again" (R) starts over, "Blast" (B) pushes the heap apart, "Measure" times the same heap without drawing. The
 * caption shows how many bodies are awake and what a physics step takes, how many are in the blue zone and how hard a
 * thrown ball last hit something (F3-061).
 */
final class HeapScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final int BODIES = 200;
    /** The first steps of the heap, in which most of it falls and lands. */
    private static final int FALLING = 120;
    private static final int MAX_THROWN = 60;
    private static final float THROW_SPEED = 25f;
    /** Cells of one metre along each side of the ground; the model has the same. */
    private static final int CELLS = 24;
    private static final String[] PREFABS = {"prefab.crate", "prefab.ball", "prefab.barrel"};

    private static final int ALL = ~0;
    /** The blast: where, how far, and the speed it gives close by, in m/s. */
    private static final Vector3 HEART = new Vector3(0f, 0.8f, 0f);
    private static final float BLAST_RANGE = 4f;
    private static final float BLAST_SPEED = 12f;
    private static final float FLASH_SECONDS = 0.2f;

    private final StepTimer timer = new StepTimer();
    private final IntArray heap = new IntArray();
    private final IntArray thrown = new IntArray();
    private final Ray ray = new Ray();
    private final IntArray found = new IntArray();
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();
    private int zone;
    private int flash;
    private float flashLeft;
    private float lastHit;
    private int blasted = -1;
    private Physics physics;
    private Label caption;
    private float seconds;
    private int shown;
    private float falling;
    private String measured = "";

    @Override
    protected void enter(EngineContext context) {
        physics = new Physics(world(), context.assets(), context.events());
        world().addSystem(new StepTimer.Start(world(), timer));
        world().addSystem(new PhysicsSystem(world(), physics));
        world().addSystem(new StepTimer.Stop(world(), timer));
        addLightAndCamera(context);
        addGround();
        addZone();
        addFlash(context);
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

    /** A zone beside the heap; its model is a see-through box of the same size. */
    private void addZone() {
        zone = world().create();
        Transform t = world().add(zone, new Transform());
        t.position.set(4f, 0.6f, 0f);
        t.scale.set(3f, 1.6f, 5f);
        world().add(zone, new Model()).asset = "model.zone";
        world().add(zone, zoneBody());
    }

    /** One metre wide; the Transform's scale makes it larger. */
    private static RigidBody zoneBody() {
        RigidBody body = new RigidBody();
        body.trigger = true;
        return body;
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

    /** Pushes what is near the heap's middle, less with distance, if nothing stands between. */
    private void blast() {
        blasted = 0;
        // A ray that starts in a body finds that body only, so it must look past the one the blast is in.
        int at = physics.overlapSphere(HEART, 0.01f, ALL, found) > 0 ? found.get(0) : World.NONE;
        physics.overlapSphere(HEART, BLAST_RANGE, ALL, found);
        for (int i = 0; i < found.size; i++) {
            int entity = found.get(i);
            if (world().get(entity, RigidBody.class).type != RigidBody.Type.DYNAMIC) {
                continue;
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
        ui().root().add(button("Blast", this::blast)).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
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
     * runs at full speed: a game with time to spare gets a slower one, and its times say little. After a first run that
     * does not count: the heap alone, with hits reported, and with 50 zones, 10 of them in the heap.
     */
    private void measure() {
        long[] time = new long[FALLING];
        run(time, false, false);
        long[] plain = new long[1500];
        String queries = run(plain, false, false);
        run(time, true, false);
        float hits = percentile(time, 0, FALLING, 50);
        long[] zones = new long[1500];
        run(zones, false, true);
        measured = String.format(Locale.ROOT,
                "Measured: falling %.2f ms median, %.2f p95   |   after 25 s %.3f ms\n"
                        + "with hits %.2f   |   with 50 zones %.2f, after 25 s %.3f\n%s",
                percentile(plain, 0, FALLING, 50), percentile(plain, 0, FALLING, 95), percentile(plain, 1440, 1500, 50),
                hits, percentile(zones, 0, FALLING, 50), percentile(zones, 1440, 1500, 50), queries);
        LOG.info(measured);
    }

    /** Steps the heap once for each place of {@code time}; gives the times of rays and casts into it afterwards. */
    private String run(long[] time, boolean hits, boolean zones) {
        World lab = new World(false);
        Physics bodies = new Physics(lab, context().assets(), context().events());
        int ground = lab.create();
        lab.add(ground, new Transform());
        lab.add(ground, ground());
        IntArray spawned = new IntArray();
        spawnHeap(lab, spawned);
        if (hits) {
            // Never reached, but from now on the library reports every contact.
            lab.get(spawned.get(0), RigidBody.class).hitSpeed = 1000f;
        }
        for (int i = 0; zones && i < 50; i++) {
            int entity = lab.create();
            lab.add(entity, new Transform()).position.set(i < 10 ? i % 5 - 2f : 20f + 2f * i, 0.8f, i % 2 - 0.5f);
            lab.add(entity, zoneBody());
        }
        bodies.step(0f);
        for (int i = 0; i < time.length; i++) {
            long start = System.nanoTime();
            bodies.step(1f / 60f);
            time[i] = System.nanoTime() - start;
        }
        String queries = String.format(Locale.ROOT, "100 rays %.2f ms   |   20 capsule casts %.2f ms",
                queries(bodies, 100, false), queries(bodies, 20, true));
        bodies.dispose();
        return queries;
    }

    /** The median time of so many rays or capsule casts down into the heap, in milliseconds. */
    private float queries(Physics bodies, int count, boolean capsules) {
        long[] time = new long[40];
        RandomXS128 random = new RandomXS128(7L);
        Vector3 from = new Vector3();
        Vector3 down = new Vector3(0f, -1f, 0f);
        for (int round = 0; round < time.length; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < count; i++) {
                from.set(random.nextFloat() * 6f - 3f, 6f, random.nextFloat() * 6f - 3f);
                if (capsules) {
                    bodies.capsuleCast(from, 0.3f, 1.8f, null, down, 10f, ALL, World.NONE, hit);
                } else {
                    bodies.raycast(from, down, 10f, ALL, hit);
                }
            }
            time[round] = System.nanoTime() - start;
        }
        return percentile(time, 0, time.length, 50);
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
        if (context().input().justPressed("blast")) {
            blast();
        }
        flashLeft = Math.max(0f, flashLeft - delta);
        world().get(flash, PointLight.class).intensity = 8f * flashLeft / FLASH_SECONDS;
        seconds += delta;
        if (MathUtils.floor(seconds) > shown) {   // once a second
            shown = MathUtils.floor(seconds);
            timer.finish();
            if (shown == 2) {
                falling = timer.average();   // the second in which most bodies fall and land
            }
            String text = String.format(Locale.ROOT,
                    "Click or tap: throw   |   %d s   %d bodies   %d awake   step %.2f ms   (falling %.2f ms)\n"
                            + "in the zone: %d   |   last hit: %.1f m/s%s",
                    shown, physics.bodyCount(), physics.awakeCount(), timer.average(), falling,
                    physics.inside(zone, found), lastHit, blasted < 0 ? "" : "   |   blast pushed " + blasted);
            caption.setText(measured.isEmpty() ? text : text + "\n" + measured);
            if (shown % 5 == 0) {
                LOG.info(text);
            }
        }
    }
}
