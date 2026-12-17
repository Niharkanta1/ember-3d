package dev.ember3d.demo.viewer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Flicker;
import dev.ember3d.render.LightCone;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.Picking;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.Locale;

/**
 * The viewer's one scene (F3-022): loads {@code levels/viewer-room.gltf} with {@link LevelLoader} (walls, pillars and
 * the platform from mesh nodes, crates and barrels from prefab nodes, the sun and lamps from glTF lights), spawns the
 * pawn at the {@code player} spawn point and walks it round the {@code waypoint} spawn points, with the top-down
 * camera following. Scorch decals start on the {@code scorch} points; a click or tap puts one on the picked surface.
 * X (or a double tap) shakes the camera. E (or the button) goes round the environments (F3-072): none, day, dusk, night
 * and one with a picture; with one the camera looks low enough to see its sky, and the level's sun is taken away,
 * because the file has its own. W (or the button) goes round the engine's particles in the air (F3-074). The level's
 * lamps flicker, and a spot light hangs from the ceiling with its cone to be seen. Every 5 seconds it logs the average frame time, for the budgets.
 */
final class ViewerScene extends Scene {

    static final String LEVEL = "level.viewer-room";
    static final String SCORCH = "texture.scorch";
    static final float WALK_SPEED = 2.5f;
    static final int MAX_SCORCHES = 64;
    static final float LOG_SECONDS = 5f;
    /** The environments E goes round; none at first. */
    static final String[] ENVIRONMENTS = {null, "env.day", "env.dusk", "env.night", "env.hills"};
    static final float BLEND_SECONDS = 3f;
    /** What W goes round (F3-074), and how many of each. */
    static final String[] AIR = {null, "ember.dust", "ember.leaves", "ember.rain", "ember.snow", "ember.fireflies"};
    static final int[] AMOUNTS = {0, 400, 90, 1200, 700, 60};
    private static final Log LOG = Log.get("demo");

    private final DecalStyle scorch = new DecalStyle(SCORCH).setSize(1.2f);
    private final Ray ray = new Ray();
    private final PickHit hit = new PickHit();
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 boxMatrix = new Matrix4();
    private final Matrix4 inverse = new Matrix4();
    private final Vector3 local = new Vector3();
    private final Vector3 normal = new Vector3();
    private Level level;
    private Patrol patrol;
    private Transform pawn;
    private CameraShake shake;
    private TopDownCamera rig;
    private int environment;
    private int sun = World.NONE;
    private DirectionalLight sunLight;
    private TextButton skyButton;
    private int air;
    private TextButton airButton;
    private Label caption;
    private int scorches;
    private float frameSeconds;
    private int frames;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().environment().show(ENVIRONMENTS[0]);
        context.renderer().lighting().ambientIntensity = 0.35f;   // the sun and lamps come from the level
        level = new LevelLoader(context.assets(), context.prefabs()).setStrict(context.config().devMode)
                .load(world(), LEVEL);
        IntArray suns = world().family(DirectionalLight.class).entities();
        if (suns.size > 0) {
            sun = suns.first();
            sunLight = world().get(sun, DirectionalLight.class);
        }
        addPawn(context);
        addCamera(context);
        addLights();
        Decals decals = context.renderer().decals();
        decals.setCapacity(MAX_SCORCHES);
        IntArray marks = level.spawnPoints("scorch", new IntArray());
        Vector3 at = new Vector3();
        for (int i = 0; i < marks.size; i++) {
            world().transforms().getWorldPosition(marks.get(i), at);
            decals.spawn(scorch, at.x, at.y, at.z, 0f, 1f, 0f, i * 70f);
            scorches++;
        }
        addCaption();
        context.renderer().materials().warmUp(world());
    }

    /** The pawn at the player spawn point, walking the waypoints in node order. */
    private void addPawn(EngineContext context) {
        Vector3 at = new Vector3();
        IntArray spawn = level.spawnPoints("player", new IntArray());
        if (spawn.size > 0) {
            world().transforms().getWorldPosition(spawn.first(), at);
        }
        int entity = context.prefabs().spawn(world(), "prefab.pawn", at.x, at.y, at.z);
        world().setName(entity, "pawn");
        pawn = world().get(entity, Transform.class);
        IntArray waypoints = level.spawnPoints("waypoint", new IntArray());
        float[] points = new float[waypoints.size * 2];
        for (int i = 0; i < waypoints.size; i++) {
            world().transforms().getWorldPosition(waypoints.get(i), at);
            points[i * 2] = at.x;
            points[i * 2 + 1] = at.z;
        }
        patrol = new Patrol(points, WALK_SPEED);
    }

    /** Flames for the level's lamps, and a lamp whose light can be seen (F3-074). */
    private void addLights() {
        IntArray lamps = world().family(PointLight.class).entities();
        for (int i = 0; i < lamps.size; i++) {
            Flicker flicker = new Flicker();
            flicker.amount = 0.35f;
            flicker.move = 0.04f;
            world().add(lamps.get(i), flicker);
        }
        int lamp = world().create();
        world().setName(lamp, "ceiling lamp");
        Transform at = world().add(lamp, new Transform());
        at.position.set(-2.5f, 4.2f, 1f);
        at.rotation.set(Vector3.X, 90f);   // shines down
        SpotLight light = world().add(lamp, new SpotLight());
        light.color.set(1f, 0.86f, 0.6f, 1f);
        light.intensity = 14f;
        light.outerAngle = 26f;
        light.innerAngle = 18f;
        world().add(lamp, new LightCone()).length = 4.4f;
    }

    /** The top-down rig (F3-019) behind the low south wall, following the pawn, kept over the rooms. */
    private void addCamera(EngineContext context) {
        int camera = world().create();
        world().setName(camera, "camera");
        rig = world().add(camera, new TopDownCamera());
        rig.target = world().ref(world().findByName("pawn"));
        rig.focusOffset.set(0f, 0.8f, 0f);
        rig.yaw = 180f;   // looks along -Z, from the south wall's side
        rig.pitch = 58f;
        rig.distance = 15f;
        rig.deadZone.set(1.2f, 0.8f);
        rig.smoothing = 5f;
        rig.lookAhead = 2.5f;
        rig.lookAheadSpeed = WALK_SPEED;
        rig.bounds = new Rectangle(-7f, -4f, 14f, 8f);
        shake = world().add(camera, new CameraShake());
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    /** Bottom centre: what to try and the scorch count; taps go through to the world. */
    private void addCaption() {
        caption = new Label(captionText(), ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        skyButton = new TextButton(skyText(), ui().skin());
        skyButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                nextEnvironment();
            }
        });
        airButton = new TextButton(airText(), ui().skin());
        airButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                nextAir();
            }
        });
        ui().root().bottom().add(panel).padBottom(ui().dp(12f));
        ui().root().add(skyButton).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
        ui().root().add(airButton).padBottom(ui().dp(12f)).padLeft(ui().dp(12f));
    }

    private String airText() {
        return "W: air " + (air == 0 ? "clear" : AIR[air].substring("ember.".length()));
    }

    /** Takes the effect in the air away over its lifetime and lets the next one come. */
    void nextAir() {
        Particles particles = context().particles();
        if (AIR[air] != null) {
            particles.surround(AIR[air], 0);
        }
        air = (air + 1) % AIR.length;
        if (AIR[air] != null) {
            particles.surround(AIR[air], AMOUNTS[air]);
        }
        particles.wind().set(air == 2 || air == 3 ? 1.6f : 0f, 0f, 0.5f);
        airButton.setText(airText());
    }

    private String skyText() {
        return "E: sky " + (environment == 0 ? "none" : ENVIRONMENTS[environment].substring("env.".length()));
    }

    /** Blends to the next environment and turns the camera to where its sky can be seen. */
    void nextEnvironment() {
        environment = (environment + 1) % ENVIRONMENTS.length;
        context().renderer().environment().show(ENVIRONMENTS[environment], BLEND_SECONDS);
        if (sunLight != null) {
            if (environment == 1) {
                world().remove(sun, DirectionalLight.class);
            } else if (environment == 0) {
                world().add(sun, sunLight);
            }
        }
        rig.pitch = environment == 0 ? 58f : 14f;
        skyButton.setText(skyText());
    }

    String captionText() {
        return "Click or tap to scorch  |  X: shake  |  scorch marks: " + Math.min(scorches, MAX_SCORCHES);
    }

    @Override
    protected void update(float delta) {
        patrol.update(delta, pawn);
        pawn.skipInterpolation();   // moved once per frame, not in fixed steps
        if (context().input().justPressed("scorch") && scorchAtPointer()) {
            scorches++;
            caption.setText(captionText());
        }
        if (context().input().justPressed("shake")) {
            shake.addTrauma(0.6f);
        }
        if (context().input().justPressed("sky")) {
            nextEnvironment();
        }
        if (context().input().justPressed("air")) {
            nextAir();
        }
        countFrame(Gdx.graphics.getDeltaTime());
    }

    /**
     * Picks the surface under the pointer (F3-020) and puts a scorch mark there, facing out of the box face that was
     * hit (boxes are what picking tests against). False when nothing was hit.
     */
    boolean scorchAtPointer() {
        Picking picking = context().renderer().picking();
        if (!picking.pick(world(), context().input().pointerRay(ray), hit)
                || !picking.localBounds(world(), hit.entity, box, boxMatrix)) {
            return false;
        }
        faceNormal(box, boxMatrix, hit.point, normal);
        context().renderer().decals().spawn(scorch, hit.point.x, hit.point.y, hit.point.z, normal.x, normal.y,
                normal.z, MathUtils.random(360f));
        return true;
    }

    /** The world normal of the face of {@code box} (placed by {@code m}) nearest to {@code point}. */
    Vector3 faceNormal(BoundingBox box, Matrix4 m, Vector3 point, Vector3 out) {
        local.set(point).mul(inverse.set(m).inv());
        float best = Float.POSITIVE_INFINITY;
        out.set(0f, 1f, 0f);
        for (int axis = 0; axis < 3; axis++) {
            float v = axis == 0 ? local.x : axis == 1 ? local.y : local.z;
            float min = axis == 0 ? box.min.x : axis == 1 ? box.min.y : box.min.z;
            float max = axis == 0 ? box.max.x : axis == 1 ? box.max.y : box.max.z;
            float size = Math.max(max - min, 1e-6f);
            float toMin = Math.abs(v - min) / size;
            float toMax = Math.abs(v - max) / size;
            if (toMin < best) {
                best = toMin;
                out.set(axis == 0 ? -1f : 0f, axis == 1 ? -1f : 0f, axis == 2 ? -1f : 0f);
            }
            if (toMax < best) {
                best = toMax;
                out.set(axis == 0 ? 1f : 0f, axis == 1 ? 1f : 0f, axis == 2 ? 1f : 0f);
            }
        }
        // normals go through the inverse transpose (scaled boxes)
        return out.rot(inverse.tra()).nor();
    }

    private void countFrame(float seconds) {
        frameSeconds += seconds;
        frames++;
        if (frameSeconds >= LOG_SECONDS) {
            float averageMs = frameSeconds * 1000f / frames;
            LOG.info(String.format(Locale.ROOT, "frame %.1f ms avg (%d fps) over %d frames, %d entities",
                    averageMs, Math.round(1000f / averageMs), frames, world().entityCount()));
            frameSeconds = 0f;
            frames = 0;
        }
    }
}
