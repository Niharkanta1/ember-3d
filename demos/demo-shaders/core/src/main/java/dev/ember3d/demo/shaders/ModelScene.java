package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.audio.SoundEmitterSystem;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.TopDownCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.ParticleEmitterSystem;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.SpotLight;

/**
 * Models with shaders and materials (F3-010, F3-011), seen through the camera rigs (F3-019): an {@link OrbitCamera}
 * circling the island once every {@link #ORBIT_SECONDS} seconds (drag to turn, pinch or wheel to zoom), or with key C a
 * {@link TopDownCamera} following a walking pawn with look-ahead; key X shakes the camera, and while pixelate is on
 * both rigs snap to its pixel grid:
 * <ul>
 *   <li>an island in a sea of the built-in {@code ember.water} ({@code material.sea}, F3-016) over a seabed with
 *       rocks, so the shore foam and the depth fade show; the game's own water shader ({@code shader.water},
 *       {@code material.water}) fills a pond among the columns;</li>
 *   <li>four rings of 10 props: the game's default shader ({@code ember.toon}, see {@link ShadersDemo}; one prop at a
 *       time flashes red through {@link Model#flash}), then
 *       {@code material.flash} (emissive, one prop at a time flashes white through {@link MaterialParams}),
 *       {@code material.metal} ({@code ember.pbr}) and {@code material.flat} ({@code ember.unlit});</li>
 *   <li>10 columns in the middle on {@code material.glow} (emissive), each pulsing through its own
 *       {@link MaterialParams};</li>
 *   <li>lights (F3-013): a warm sun casting the shadow map, four coloured point lights circling the island once
 *       every {@link #LIGHT_SECONDS} seconds, a spotlight on the columns, and fog into the sky colour;</li>
 *   <li>outlines (F3-015) on the props and columns, switched with key 8;</li>
 *   <li>the effects library (F3-016) on the island's diagonals: a dissolving crate ({@code ember.dissolve}), a lava
 *       rock ({@code ember.scroll}), a pawn with a rim ({@code ember.rim}) and a hologram pawn
 *       ({@code ember.hologram});</li>
 *   <li>300 instanced bolts landing on the island and leaving scorch decals (F3-018) and sparks and smoke (F3-031, see
 *       {@link Projectiles}),
 *       hidden with key 9;</li>
 *   <li>split screen and a monitor with key B (F3-123), see {@link ViewShowcase};</li>
 *   <li>effects of several emitters with key E (F3-120), see {@link EffectsScene};</li>
 *   <li>post effects (F3-014) in presets, see {@link PostShowcase}, named by a caption at the bottom (F3-017).</li>
 * </ul>
 */
final class ModelScene extends Scene {

    static final float ORBIT_SECONDS = 40f;
    static final float ORBIT_DISTANCE = 18f;
    static final float ORBIT_PITCH = 28f;
    /** The walking pawn's loop: radius in metres and seconds per lap. */
    static final float WALK_RADIUS = 6f;
    static final float WALK_SECONDS = 14f;
    static final float SHAKE_TRAUMA = 0.5f;
    static final String[] PROPS = {"model.crate", "model.rock", "model.pawn"};
    /** The material of each ring of props, inside out; null is the glTF material with the default shader. */
    static final String[] RING_MATERIALS = {null, "material.flash", "material.metal", "material.flat"};
    static final String COLUMN_MATERIAL = "material.glow";
    static final String WATER_MATERIAL = "material.water";
    static final String SEA_MATERIAL = "material.sea";
    /** The effect props on the island's diagonals (F3-016): model and material; their scales follow. */
    static final String[][] EFFECTS = {{"model.crate", "material.dissolve"}, {"model.rock", "material.lava"},
        {"model.pawn", "material.rim"}, {"model.pawn", "material.hologram"}};
    static final float[] EFFECT_SCALES = {1.8f, 2.2f, 1.6f, 1.6f};
    static final float DISSOLVE_SECONDS = 5f;
    /** Seconds between hits on the flash ring, and how long a flash lasts. */
    static final float HIT_INTERVAL = 0.4f;
    static final float FLASH_SECONDS = 0.3f;
    static final float FLASH_STRENGTH = 3f;
    static final float LIGHT_SECONDS = 12f;
    static final float OUTLINE_WIDTH = 2f;
    static final float LIGHT_RADIUS = 6.5f;
    /** The point lights' colours. */
    static final Color[] LIGHT_COLORS = {new Color(1f, 0.55f, 0.2f, 1f), new Color(0.2f, 0.8f, 1f, 1f),
        new Color(1f, 0.3f, 0.8f, 1f), new Color(0.4f, 1f, 0.35f, 1f)};

    private final MaterialParams[] flashes = new MaterialParams[10];
    private final Model[] modelFlashes = new Model[10];
    private MaterialParams dissolve;
    private final float[] flashLeft = new float[10];
    private final MaterialParams[] pulses = new MaterialParams[10];
    private final Transform[] lamps = new Transform[LIGHT_COLORS.length];
    private final PostShowcase post = new PostShowcase();
    private final Projectiles projectiles = new Projectiles();
    private final ViewShowcase views = new ViewShowcase();
    private final com.badlogic.gdx.utils.Array<Outline> outlines = new com.badlogic.gdx.utils.Array<>();
    /** The wall that comes with the see-through window (F3-081), and the window's look: 0 off, then each style. */
    private Transform wall;
    private Model wallModel;
    private int window;
    private Label caption;
    private OrbitCamera orbit;
    private TopDownCamera topDown;
    private CameraShake shake;
    private Transform walker;
    // pick mode (F3-020): the model under the pointer, boxed by the debug overlay
    private boolean picking;
    private int picked = World.NONE;
    private final Ray ray = new Ray();
    private final PickHit hit = new PickHit();
    private final BoundingBox pickedBox = new BoundingBox();
    private final Matrix4 pickedMatrix = new Matrix4();
    private float time;
    private float nextHit;
    private int hitIndex;

    @Override
    protected void enter(EngineContext context) {
        Transform sea = spawn("sea", "model.crate", SEA_MATERIAL, 0f, -0.2f, 0f);
        sea.scale.set(80f, 0.02f, 80f);
        Transform seabed = spawn("seabed", "model.crate", null, 0f, -2.6f, 0f);
        seabed.scale.set(80f, 0.1f, 80f);
        Transform shelf = spawn("shelf", "model.crate", null, 0f, -1.7f, 0f);   // shallow water round the island
        shelf.scale.set(31f, 1f, 31f);
        Transform island = spawn("island", "model.crate", null, 0f, -1f, 0f);
        island.scale.set(24f, 1f, 24f);
        Transform pond = spawn("pond", "model.crate", WATER_MATERIAL, 0f, 0f, 0f);
        pond.scale.set(2.4f, 0.03f, 2.4f);
        for (int i = 0; i < 12; i++) {
            float a = i * MathUtils.PI2 / 12f + 0.2f;
            float r = 14f + (i % 3) * 1.6f;
            Transform rock = spawn("reef-" + i, "model.rock", null, MathUtils.cos(a) * r, -1.5f + (i % 4) * 0.3f,
                    MathUtils.sin(a) * r);
            rock.scale.set(2f, 2f, 2f);
            rock.setRotation(i * 53f, 0f, 0f);
        }
        for (int i = 0; i < EFFECTS.length; i++) {
            float x = i % 2 == 0 ? 7.2f : -7.2f;
            float z = i < 2 ? 7.2f : -7.2f;
            Transform t = spawn("effect-" + i, EFFECTS[i][0], EFFECTS[i][1], x, 0f, z);
            t.scale.set(EFFECT_SCALES[i], EFFECT_SCALES[i], EFFECT_SCALES[i]);
        }
        dissolve = add(world().findByName("effect-0"));
        for (int i = 0; i < 40; i++) {
            int ring = i / 10;
            float radius = 3f + ring * 2.5f;
            float a = (i % 10) * MathUtils.PI2 / 10f + ring * 0.3f;
            Transform t = spawn("prop-" + i, PROPS[i % PROPS.length], RING_MATERIALS[ring], MathUtils.cos(a) * radius,
                    0f, MathUtils.sin(a) * radius);
            t.setRotation(i * 37f, 0f, 0f);
            outline(world().findByName("prop-" + i));
            if (ring == 0) {
                modelFlashes[i % 10] = world().get(world().findByName("prop-" + i), Model.class);
            } else if (ring == 1) {
                flashes[i % 10] = add(world().findByName("prop-" + i));
            }
        }
        for (int i = 0; i < 10; i++) {
            float a = i * MathUtils.PI2 / 10f + 0.15f;
            spawn("column-" + i, "model.column", COLUMN_MATERIAL, MathUtils.cos(a) * 1.6f, 0f, MathUtils.sin(a) * 1.6f);
            pulses[i] = add(world().findByName("column-" + i));
            outline(world().findByName("column-" + i));
        }
        addLights(context);
        projectiles.enter(world(), context.particles(), context.audio());
        world().addSystem(new ParticleEmitterSystem(world(), context.particles()));   // F3-031
        world().addSystem(new SoundEmitterSystem(world(), context.audio()));   // F3-032
        post.enter(context.renderer().postEffects());
        addCameras(context);
        views.enter(context, world(), ui());
        addCaption();
        context.renderer().materials().warmUp(world());
    }

    /** The camera entity with both rigs and a shake (F3-019), and the pawn the top-down rig follows. */
    private void addCameras(EngineContext context) {
        spawn("walker", "model.pawn", null, WALK_RADIUS, 0f, 0f);
        int walkerEntity = world().findByName("walker");
        walker = world().get(walkerEntity, Transform.class);
        outline(walkerEntity);
        wall = spawn("wall", "model.crate", "material.wall", 0f, 0f, 0f);
        wall.scale.set(4f, 3f, 0.3f);
        wallModel = world().get(world().findByName("wall"), Model.class);
        wallModel.visible = false;
        outline(world().findByName("wall"));

        int camera = world().create();
        world().setName(camera, "camera");
        orbit = world().add(camera, new OrbitCamera());
        orbit.focus.set(0f, 0.5f, 0f);
        orbit.yaw = 180f;   // starts on the +Z side, looking at the island along -Z
        orbit.pitch = ORBIT_PITCH;
        orbit.distance = ORBIT_DISTANCE;
        orbit.autoRotate = 360f / ORBIT_SECONDS;
        topDown = world().add(camera, new TopDownCamera());
        topDown.target = world().ref(walkerEntity);
        topDown.focusOffset.set(0f, 0.8f, 0f);
        topDown.distance = 12f;
        topDown.pitch = 60f;
        topDown.deadZone.set(1f, 0.6f);
        topDown.smoothing = 6f;
        topDown.lookAhead = 2.5f;
        topDown.lookAheadSpeed = 2.5f;
        topDown.enabled = false;
        shake = world().add(camera, new CameraShake());
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    /** "orbit camera" or "top-down camera" for the caption. */
    String cameraLabel() {
        return topDown.enabled ? "top-down camera" : "orbit camera";
    }

    /** The caption naming the post preset (F3-017): bottom centre, on a panel, letting taps through. */
    private void addCaption() {
        Table root = ui().root();
        caption = new Label(captionText(), ui().skin());
        caption.setAlignment(Align.center);
        Table panel = new Table();
        panel.setBackground(ui().skin().getDrawable("panel"));
        panel.add(caption).pad(ui().dp(6f), ui().dp(12f), ui().dp(6f), ui().dp(12f));
        panel.setTouchable(Touchable.disabled);
        root.bottom().add(panel).padBottom(ui().dp(12f));
        post.captionChanged();
    }

    private void addLights(EngineContext context) {
        Lighting lighting = context.renderer().lighting();
        lighting.reset();
        lighting.ambientIntensity = 0.35f;
        lighting.fog = true;
        lighting.fogStart = 22f;
        lighting.fogEnd = 60f;

        int sun = world().create();
        world().setName(sun, "sun");
        Transform st = new Transform();
        st.position.set(10f, 16f, 7f);
        st.lookAt(0f, 0f, 0f);
        world().add(sun, st);
        DirectionalLight light = new DirectionalLight();
        light.color.set(1f, 0.93f, 0.82f, 1f);
        light.intensity = 3.2f;
        world().add(sun, light);

        for (int i = 0; i < lamps.length; i++) {
            int lamp = world().create();
            world().setName(lamp, "lamp-" + i);
            lamps[i] = new Transform();
            world().add(lamp, lamps[i]);
            PointLight point = new PointLight();
            point.color.set(LIGHT_COLORS[i]);
            point.intensity = 5f;
            point.range = 9f;
            world().add(lamp, point);
        }
        placeLamps();

        int spot = world().create();
        world().setName(spot, "spot");
        Transform t = new Transform();
        t.position.set(0f, 7f, 0f);
        t.lookAt(0f, 0f, 0f);
        world().add(spot, t);
        SpotLight cone = new SpotLight();
        cone.intensity = 60f;
        cone.range = 12f;
        cone.outerAngle = 22f;
        cone.innerAngle = 14f;
        world().add(spot, cone);
    }

    private void placeLamps() {
        for (int i = 0; i < lamps.length; i++) {
            float a = MathUtils.PI2 * (time / LIGHT_SECONDS + i / (float) lamps.length);
            lamps[i].position.set(MathUtils.cos(a) * LIGHT_RADIUS, 1.4f, MathUtils.sin(a) * LIGHT_RADIUS);
        }
    }

    private void outline(int entity) {
        Outline outline = new Outline();
        world().add(entity, outline);
        outlines.add(outline);
    }

    private MaterialParams add(int entity) {
        MaterialParams params = new MaterialParams();
        world().add(entity, params);
        return params;
    }

    private Transform spawn(String name, String model, String material, float x, float y, float z) {
        int entity = world().create();
        world().setName(entity, name);
        Transform transform = new Transform();
        transform.position.set(x, y, z);
        world().add(entity, transform);
        Model m = new Model(model);
        m.material = material;
        world().add(entity, m);
        return transform;
    }

    @Override
    protected void exit() {
        views.exit();
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("effects")) {
            context().scenes().replace(new EffectsScene());
            return;
        }
        time += delta;
        post.update(delta, context().input());
        boolean cameraSwitched = context().input().justPressed("next_camera");
        if (cameraSwitched) {
            topDown.enabled = !topDown.enabled;
            orbit.enabled = !topDown.enabled;
        }
        boolean pickChanged = updatePicking();
        boolean viewChanged = context().input().justPressed("next_view");
        if (viewChanged) {
            views.next();
        }
        if (post.captionChanged() || cameraSwitched || pickChanged || viewChanged) {
            caption.setText(captionText());
        }
        if (context().input().justPressed("shake")) {
            shake.addTrauma(SHAKE_TRAUMA);
        }
        orbit.pixelSnap = post.pixelSnap();
        topDown.pixelSnap = post.pixelSnap();
        walk();
        views.update(walker, ui(), context().renderer().screenWidth(), context().renderer().screenHeight());
        if (context().input().justPressed("window")) {
            showWindow((window + 1) % (SeeThroughWindow.Style.values().length + 1));
        }
        updateWall();
        if (context().input().justPressed("toggle_outlines")) {
            for (Outline o : outlines) {
                o.width = o.width > 0f ? 0f : OUTLINE_WIDTH;
            }
        }
        projectiles.update(delta, context().renderer().decals(), context().particles(), context().audio(),
                context().input().justPressed("toggle_projectiles"));
        placeLamps();
        if (time >= nextHit) {
            nextHit = time + HIT_INTERVAL;
            flashLeft[hitIndex] = FLASH_SECONDS;
            hitIndex = (hitIndex + 3) % flashes.length;
        }
        for (int i = 0; i < flashes.length; i++) {
            flashLeft[i] = Math.max(0f, flashLeft[i] - delta);
            flashes[i].set("emissionStrength", FLASH_STRENGTH * flashLeft[i] / FLASH_SECONDS);
            // the inner ring flashes one step later, through Model.flash, which every shader shows (F3-016)
            modelFlashes[(i + 1) % 10].flash.set(1f, 0.2f, 0.15f, flashLeft[i] / FLASH_SECONDS);
        }
        dissolve.set("amount", 0.5f - 0.5f * MathUtils.cos(time * MathUtils.PI2 / DISSOLVE_SECONDS));
        for (int i = 0; i < pulses.length; i++) {
            pulses[i].set("emissionStrength", 0.8f + 0.7f * MathUtils.sin(time * 3f + i * 0.63f));
        }
    }

    /** The see-through window's look (F3-081): 0 off, then dithered, cut with the leafy mask, and smooth. */
    private void showWindow(int look) {
        window = look;
        wallModel.visible = look > 0;
        SeeThroughWindow w = context().renderer().seeThrough().setEnabled(look > 0);
        if (look > 0) {
            SeeThroughWindow.Style style = SeeThroughWindow.Style.values()[look - 1];
            w.setStyle(style).setMask(style == SeeThroughWindow.Style.CUT ? SeeThroughWindow.LEAFY_MASK
                    : SeeThroughWindow.SOFT_MASK);
        }
    }

    /** Keeps the wall between the camera and the walking pawn, which the window shows. */
    private void updateWall() {
        if (window == 0) {
            return;
        }
        com.badlogic.gdx.math.Vector3 eye = context().renderer().camera().position;
        float dx = eye.x - walker.position.x;
        float dz = eye.z - walker.position.z;
        float length = Math.max(0.01f, (float) Math.sqrt(dx * dx + dz * dz));
        wall.position.set(walker.position.x + dx / length * 2f, 0f, walker.position.z + dz / length * 2f);
        wall.setRotation(MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees, 0f, 0f);
        wall.skipInterpolation();
        context().renderer().seeThrough().setFocus(walker.position.x, 0.8f, walker.position.z);
    }

    /** The post preset's caption plus the camera mode, and the picked model in pick mode. */
    private String captionText() {
        String text = post.caption() + "  |  " + cameraLabel() + " (C)"
                + (views.label().isEmpty() ? "" : "  |  " + views.label() + " (B)");
        return picking ? text + "  |  picked: " + pickedLabel() + " (P)" : text;
    }

    /**
     * Pick mode (F3-020), toggled with P: the model under the mouse, or under the last touch on a phone, is picked
     * every frame; the debug overlay (turned on with it) draws its oriented box and a cross where the ray meets it.
     * True when the caption must change.
     */
    boolean updatePicking() {
        boolean changed = false;
        if (context().input().justPressed("pick_mode")) {
            picking = !picking;
            picked = World.NONE;
            if (picking) {
                context().debug().setVisible(true);
            }
            changed = true;
        }
        if (!picking) {
            return changed;
        }
        int now = context().renderer().picking().pick(world(), context().input().pointerRay(ray), hit) ? hit.entity
                : World.NONE;
        if (now != picked) {
            picked = now;
            changed = true;
        }
        if (picked != World.NONE && context().renderer().picking().localBounds(world(), picked, pickedBox,
                pickedMatrix)) {
            context().debug().box(pickedBox, pickedMatrix, Color.YELLOW);
            context().debug().cross(hit.point.x, hit.point.y, hit.point.z, 0.4f, Color.RED);
        }
        return changed;
    }

    /** The picked entity's name, or its model asset, or "nothing". */
    String pickedLabel() {
        if (picked == World.NONE) {
            return "nothing";
        }
        String name = world().name(picked);
        return name != null ? name : world().get(picked, Model.class).asset;
    }

    /** Whether pick mode is on (tests). */
    boolean picking() {
        return picking;
    }

    /** Walks the pawn round its loop, facing where it goes; no interpolation, as it moves once per frame. */
    private void walk() {
        float a = MathUtils.PI2 * time / WALK_SECONDS;
        float wobble = 1f + 0.35f * MathUtils.sin(3f * a);   // a lobed loop, so the look-ahead turns visibly
        float x = MathUtils.cos(a) * WALK_RADIUS * wobble;
        float z = MathUtils.sin(a) * WALK_RADIUS * wobble;
        float dx = x - walker.position.x;
        float dz = z - walker.position.z;
        if (dx * dx + dz * dz > 1e-8f) {
            walker.lookAt(x + dx, 0f, z + dz);
        }
        walker.position.set(x, 0f, z);
        walker.skipInterpolation();
    }
}
