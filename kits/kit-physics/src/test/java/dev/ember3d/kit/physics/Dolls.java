package dev.ember3d.kit.physics;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.internal.AnimationPlayer;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.camera.ShoulderCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.character.AimBodySystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.character.FootIkSystem;
import dev.ember3d.render.Model;
import java.lang.reflect.Proxy;
import net.mgsx.gltf.loaders.glb.GLBLoader;

/** A player with the dummy's bones, seen by a camera over the shoulder, played as a game plays it (F3-161). */
final class Dolls implements AutoCloseable {

    private static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": { "actions": { "jump": ["SPACE"] }, "axes": {
                "look": { "left": ["LEFT"], "right": ["RIGHT"], "up": ["UP"], "down": ["DOWN"] },
                "move": { "left": ["A"], "right": ["D"], "up": ["W"], "down": ["S"] } } } } }
            """;
    private static com.badlogic.gdx.graphics.g3d.Model dummy;

    static {
        GdxNativesLoader.load();   // a camera multiplies matrices natively
    }

    final Shooting shooting = new Shooting();
    final Ground g = shooting.g;
    final TimeState time = new TimeState(Ground.STEP);
    final DefaultInput input = new DefaultInput(time, new DefaultEventBus(false));
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 1920f, 1080f);
    final ShoulderCamera rig;
    final int hero;
    final ModelInstance shown = new ModelInstance(dummy());
    final Animator animator;
    private final AnimationPlayer player = new AnimationPlayer(g.events);
    private long nextDelta;
    private final GameLoop loop = new GameLoop(() -> nextDelta, time, this::phase, 5);

    Dolls(float x, float y, float z) {
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        g.floor();
        hero = g.hero(x, y, z);
        g.world.add(hero, new CharacterControls());
        g.world.add(hero, new Model("model.dummy"));
        g.at(hero).scale.set(0.75f, 0.75f, 0.75f);
        animator = g.world.add(hero, new Animator("Idle"));
        rig = g.world.add(g.world.create(), new ShoulderCamera());
        rig.target = g.world.ref(hero);
        g.world.addSystem(new CharacterControlsSystem(g.world, input, camera));
        g.world.addSystem(new AimBodySystem(g.world, time));
        g.world.addSystem(new FootIkSystem(g.world, time, g.characters));
        g.world.addSystem(new ShoulderCameraSystem(g.world, camera, time, input, new PhysicsCameraProbe(g.physics)));
    }

    private static com.badlogic.gdx.graphics.g3d.Model dummy() {
        if (dummy == null) {
            Gdx.files = new HeadlessFiles();
            Gdx.graphics = new MockGraphics();
            Gdx.gl = stub(GL20.class);
            Gdx.gl20 = Gdx.gl;
            Gdx.app = stub(Application.class);
            dummy = new GLBLoader().load(Gdx.files.internal("../../demos/demo-fps/core/assets/models/dummy.glb"))
                    .scene.model;
            Gdx.files = null;
            Gdx.graphics = null;
            Gdx.gl = null;
            Gdx.gl20 = null;
            Gdx.app = null;
        }
        return dummy;
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L
                    : r == float.class ? (Object) 0f : r == String.class ? "" : null;
        }));
    }

    private void phase(Phase phase) {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        }
        g.world.runPhase(phase, time);
    }

    void frame(double seconds) {
        nextDelta = Math.round(seconds * 1e9);
        loop.frame();
        draw((float) seconds);
        g.events.beginFrame();
        g.events.flush();
    }

    private void draw(float delta) {
        player.beginFrame(g.world, delta, time.alpha());
        player.attach(entity -> {
            g.world.transforms().getInterpolatedWorldMatrix(entity, time.alpha(), shown.transform);
            player.animate(entity, shown, null, true);
            return shown;
        });
        player.endFrame();
    }

    /** For those that hold nothing: the poses without attachments. */
    void drawAlone(float delta) {
        player.beginFrame(g.world, delta, time.alpha());
        g.world.transforms().getInterpolatedWorldMatrix(hero, time.alpha(), shown.transform);
        player.animate(hero, shown, null, true);
        player.endFrame();
    }

    /** Where a bone was drawn, in the world. */
    Matrix4 bone(String name) {
        return new Matrix4(shown.transform).mul(shown.getNode(name).globalTransform);
    }

    Vector3 at(String bone) {
        return bone(bone).getTranslation(new Vector3());
    }

    /** Turns the camera until the cross is on a place. */
    void lookAt(Vector3 place) {
        for (int i = 0; i < 12; i++) {
            Vector3 way = new Vector3(place).sub(rig.shoulder);
            rig.yaw = (float) Math.toDegrees(Math.atan2(way.x, way.z));
            rig.pitch = (float) Math.toDegrees(Math.asin(way.nor().y));
            g.world.runPhase(Phase.LATE, time);
        }
    }

    @Override
    public void close() {
        g.close();
    }
}
