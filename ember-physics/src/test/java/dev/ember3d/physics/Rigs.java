package dev.ember3d.physics;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.Bones;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A world with physics and ragdolls (F3-089), and figures whose skeletons stand in for animated models: each frame is
 * a fixed step, the update, and the render pass's call of the pose hook.
 */
final class Rigs implements AutoCloseable {

    static final float STEP = 1f / 60f;

    /** Seven parts: hips, spine, head and two legs of two parts each, in metres. */
    static final String FIGURE = "{ \"skeleton\": \"test\", \"parts\": ["
            + " { \"bone\": \"hips\", \"radius\": 0.12, \"length\": 0.2, \"mass\": 0.25 },"
            + " { \"bone\": \"spine\", \"parent\": \"hips\", \"radius\": 0.12, \"length\": 0.3, \"mass\": 0.25,"
            + "   \"swing\": 20, \"twist\": [-15, 15] },"
            + " { \"bone\": \"head\", \"parent\": \"spine\", \"radius\": 0.1, \"length\": 0.2, \"mass\": 0.1,"
            + "   \"swing\": [35, 30], \"twist\": [-40, 40], \"fast\": true },"
            + " { \"bone\": \"upperleg.l\", \"parent\": \"hips\", \"radius\": 0.07, \"length\": 0.42, \"mass\": 0.1,"
            + "   \"swing\": 55, \"twist\": [-20, 20] },"
            + " { \"bone\": \"lowerleg.l\", \"parent\": \"upperleg.l\", \"radius\": 0.06, \"length\": 0.42, \"mass\": 0.1,"
            + "   \"swing\": 65, \"twist\": [-5, 5] },"
            + " { \"bone\": \"upperleg.r\", \"parent\": \"hips\", \"radius\": 0.07, \"length\": 0.42, \"mass\": 0.1,"
            + "   \"swing\": 55, \"twist\": [-20, 20] },"
            + " { \"bone\": \"lowerleg.r\", \"parent\": \"upperleg.r\", \"radius\": 0.06, \"length\": 0.42, \"mass\": 0.1,"
            + "   \"swing\": 65, \"twist\": [-5, 5] } ],"
            + " \"apart\": [[\"upperleg.l\", \"upperleg.r\"], [\"spine\", \"upperleg.l\"], [\"spine\", \"upperleg.r\"]] }";

    /** A skeleton of matrices: what a model instance's nodes are to {@link Bones}. The entity's transform is not used. */
    static final class FakeBones implements Bones {
        final List<String> names = new ArrayList<>();
        final List<Integer> parents = new ArrayList<>();
        final List<Matrix4> local = new ArrayList<>();
        final List<Matrix4> global = new ArrayList<>();
        final List<Boolean> set = new ArrayList<>();
        int applied;

        int bone(String name, int parent, float x, float y, float z, float turnZ) {
            names.add(name);
            parents.add(parent);
            local.add(new Matrix4().set(new Vector3(x, y, z), new Quaternion(Vector3.Z, turnZ)));
            global.add(new Matrix4());
            set.add(false);
            settle();
            return names.size() - 1;
        }

        /** Works out every bone's pose from those above. */
        void settle() {
            for (int i = 0; i < names.size(); i++) {
                int parent = parents.get(i);
                global.get(i).set(parent < 0 ? new Matrix4() : global.get(parent)).mul(local.get(i));
            }
        }

        Vector3 at(String name) {
            return global.get(find(name)).getTranslation(new Vector3());
        }

        @Override
        public int count() {
            return names.size();
        }

        @Override
        public int find(String name) {
            return names.indexOf(name);
        }

        @Override
        public String name(int bone) {
            return names.get(bone);
        }

        @Override
        public int parent(int bone) {
            return parents.get(bone);
        }

        @Override
        public Matrix4 world(int bone, Matrix4 out) {
            return out.set(global.get(bone));
        }

        @Override
        public void setWorld(int bone, Matrix4 pose) {
            global.get(bone).set(pose);
            int parent = parents.get(bone);
            local.get(bone).set(parent < 0 ? new Matrix4() : new Matrix4(global.get(parent)).inv()).mul(pose);
            set.set(bone, true);
        }

        @Override
        public void apply() {
            for (int i = 0; i < names.size(); i++) {
                if (!set.get(i)) {
                    int parent = parents.get(i);
                    global.get(i).set(parent < 0 ? new Matrix4() : global.get(parent)).mul(local.get(i));
                }
                set.set(i, false);
            }
            applied++;
        }
    }

    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final Map<String, JsonValue> files = new HashMap<>();
    final Physics physics;
    final Ragdolls ragdolls;
    final List<Object> sent = new ArrayList<>();
    final Map<Integer, FakeBones> skeletons = new HashMap<>();
    private final TimeState time = new TimeState(STEP);
    private final Time frame = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(), new Class<?>[] {Time.class},
            (proxy, method, args) -> method.getName().equals("delta") || method.getName().equals("unscaledDelta")
                    ? STEP : method.invoke(time, args));
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains" -> files.containsKey((String) args[0]);
                case "get" -> files.get((String) args[0]);
                case "path" -> "ragdolls/" + args[0] + ".ragdoll.json";
                default -> null;
            });

    Rigs() {
        this(new PhysicsConfig());
    }

    Rigs(PhysicsConfig config) {
        physics = new Physics(world, assets, events, config);
        world.addSystem(new PhysicsSystem(world, physics));
        ragdolls = new Ragdolls(physics, assets, events);
        world.addSystem(ragdolls);
        events.monitor(sent::add);
        files.put("ragdoll.figure", new JsonReader().parse(FIGURE));
    }

    /** A static box whose top is at y = 0. */
    int floor() {
        int e = world.create();
        world.add(e, new Transform()).teleport(0f, -0.5f, 0f);
        RigidBody body = world.add(e, new RigidBody());
        body.halfExtents.set(40f, 0.5f, 40f);
        return e;
    }

    /** A standing figure at (x, z): a root, hips at 1 m, spine and head up, legs down, and a hand that is no part. */
    int figure(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Model()).asset = "model.figure";
        FakeBones b = new FakeBones();
        int root = b.bone("root", -1, x, 0f, z, 0f);
        int hips = b.bone("hips", root, 0f, 1f, 0f, 0f);
        int spine = b.bone("spine", hips, 0f, 0.25f, 0f, 0f);
        b.bone("head", spine, 0f, 0.35f, 0f, 0f);
        b.bone("hand", spine, 0.3f, 0.2f, 0f, 0f);
        int left = b.bone("upperleg.l", hips, 0.12f, 0f, 0f, 180f);
        b.bone("lowerleg.l", left, 0f, 0.45f, 0f, 0f);
        int right = b.bone("upperleg.r", hips, -0.12f, 0f, 0f, 180f);
        b.bone("lowerleg.r", right, 0f, 0.45f, 0f, 0f);
        skeletons.put(e, b);
        return e;
    }

    Ragdoll ragdoll(int figure) {
        Ragdoll r = world.add(figure, new Ragdoll());
        r.data = "ragdoll.figure";
        return r;
    }

    /** One frame: a fixed step, the update, and the render pass, each step with its flush. */
    void frame() {
        events.beginFrame();
        world.runPhase(Phase.FIXED, time);
        events.flush();
        world.runPhase(Phase.UPDATE, frame);
        events.flush();
        render();
        events.flush();
    }

    /** The render pass: each figure's pose hook, when it has one that answers. */
    void render() {
        for (Map.Entry<Integer, FakeBones> e : skeletons.entrySet()) {
            int entity = e.getKey();
            PoseOverride o = world.isAlive(entity) ? world.get(entity, PoseOverride.class) : null;
            if (o != null && o.source != null && o.source.pose(entity, e.getValue(), STEP)) {
                continue;
            }
            e.getValue().settle();   // the animation poses it
        }
    }

    void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            frame();
        }
    }

    Ragdoll get(int figure) {
        return world.get(figure, Ragdoll.class);
    }

    <T> List<T> sent(Class<T> type) {
        return sent.stream().filter(type::isInstance).map(type::cast).toList();
    }

    /** The largest gap at any joint of the figure's parts, in metres. */
    float widestJoint(int figure) {
        float worst = 0f;
        for (int part : get(figure).parts) {
            if (world.isAlive(part) && world.has(part, Joint.class)) {
                worst = Math.max(worst, physics.getJointPosition(part));
            }
        }
        return worst;
    }

    /** How far the lowest point of any part is above y = 0 (negative: below). */
    float lowest(int figure) {
        Ragdoll r = get(figure);
        float low = Float.MAX_VALUE;
        Vector3 tip = new Vector3();
        for (int i = 0; i < r.parts.length; i++) {
            Transform t = world.get(r.parts[i], Transform.class);
            RigidBody body = world.get(r.parts[i], RigidBody.class);
            float reach = body.height / 2f - body.radius;
            tip.set(0f, reach, 0f).mul(t.rotation);
            low = Math.min(low, t.position.y - Math.abs(tip.y) - body.radius);
        }
        return low;
    }

    @Override
    public void close() {
        world.clear();
    }
}
