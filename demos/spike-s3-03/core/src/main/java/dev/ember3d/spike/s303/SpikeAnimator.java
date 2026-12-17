package dev.ember3d.spike.s303;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.graphics.g3d.utils.BaseAnimationController;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.ecs.Transform;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.animation.internal.AnimationPlayer;
import dev.ember3d.render.internal.ModelAnimator;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The spike's stand-in for the engine's AnimationPlayer: runs the tests on the first dummy it is given, then measures
 * the cost of each way to animate, then shows the results side by side.
 */
final class SpikeAnimator implements ModelAnimator {

    static final int CROWD = 30;
    static final int SHOW = 6;
    private static final String WALK = "Walking_A";
    private static final String RUN = "Running_A";
    private static final String SHOOT = "1H_Ranged_Shooting";
    private static final String DODGE = "Dodge_Forward";
    /** All but the first beside 6 ms of other work, as a game has it. Engine: what F3-067 made of the spike. */
    private static final String[] MODES = {"no animation", "libGDX: one clip", "engine: one clip",
        "libGDX: cross-fade", "engine: cross-fade", "engine: walk-run blend", "spike: blend + layer + root motion",
        "engine: blend + layer + root motion (F3-068)"};
    private static final int WARM_UP = 90;
    private static final int FRAMES = 240;

    /** libGDX's blending of several clips, made callable. */
    private static final class GdxBlend extends BaseAnimationController {
        GdxBlend(ModelInstance instance) {
            super(instance);
        }

        void two(Animation first, float firstTime, Animation second, float secondTime) {
            begin();
            apply(first, firstTime, 1f);
            apply(second, secondTime, 1f);
            end();
        }
    }

    /** One dummy. */
    private static final class Actor {
        int index;
        ModelInstance instance;
        Array<Node> nodes;
        float phase;
        Rig.Player shoot;
        Rig.Player dodge;
        GdxBlend gdx;
        Rig.Skin skin;
        Animation upperOnly;
        int mode = -1;
        AnimationController controller;
        final Animator animator = new Animator();
    }

    private final AnimationPlayer engine;
    /** What the fixed steps since the last frame took; the scene adds it up. */
    long stepNanos;

    private final Consumer<String> report;
    private final IntMap<Actor> actors = new IntMap<>();
    private World world;
    private Rig rig;
    private float[] upper;
    private Rig.Pose a;
    private Rig.Pose b;
    private Rig.Pose c;
    private int mode;
    private int frame;
    private long frameStart;
    private float delta;
    private long nanos;
    private long spin;
    private long matrixNanos;
    private double matrixSum;
    private final float[] cost = new float[FRAMES];
    private final float[] interval = new float[FRAMES];
    private long garbage;
    private int drawn;
    boolean tested;
    boolean showing;

    SpikeAnimator(Consumer<String> report, Assets assets, EventBus events) {
        this.report = report;
        engine = new AnimationPlayer(events, assets);
    }

    private static String f(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }

    @Override
    public void beginFrame(World world, float gameDelta, float alpha) {
        this.world = world;
        long now = System.nanoTime();
        delta = frameStart == 0L ? 0f : Math.min(0.1f, (now - frameStart) / 1e9f);
        if (tested && !showing && frame > WARM_UP && frame <= WARM_UP + FRAMES) {
            interval[frame - WARM_UP - 1] = (now - frameStart) / 1e6f;
        }
        frameStart = now;
        nanos = stepNanos;
        stepNanos = 0L;
        matrixNanos = 0L;
        drawn = 0;
        engine.beginFrame(world, delta, 1f);
        if (tested && !showing && mode > 0) {
            while (System.nanoTime() - now < 6_000_000L) {
                spin++;
            }
        }
    }

    @Override
    public void animate(int entity, ModelInstance instance, AnimationController none, boolean seen) {
        if (!tested) {
            ModelInstance own = new ModelInstance(instance.model);
            test(own, new AnimationController(own));
            tested = true;
            frame = 0;
            return;
        }
        Actor actor = actors.get(entity);
        if (actor == null || actor.instance != instance) {
            actor = new Actor();
            actor.index = actors.size;
            actor.instance = instance;
            actor.nodes = Rig.nodesOf(instance.nodes);
            actor.phase = actor.index * 0.137f % 1f;
            actor.shoot = new Rig.Player(rig, SHOOT, 0.2f);
            actor.dodge = new Rig.Player(rig, DODGE);
            actor.skin = new Rig.Skin(rig, instance);
            actor.controller = new AnimationController(new ModelInstance(instance.model));
            world.add(entity, actor.animator);
            actors.put(entity, actor);
        }
        drawn++;
        long t0 = System.nanoTime();
        if (showing) {
            show(entity, actor);
        } else {
            crowd(entity, actor);
        }
        nanos += System.nanoTime() - t0;
    }

    @Override
    public void endFrame() {
        if (!tested || showing || drawn < CROWD) {
            return;
        }
        frame++;
        if (frame == WARM_UP) {
            garbage = -SpikeDemo.allocatedBytes.getAsLong();
        }
        if (frame > WARM_UP && frame <= WARM_UP + FRAMES) {
            cost[frame - WARM_UP - 1] = nanos / 1e6f;
            matrixSum += matrixNanos / 1e6;
        }
        if (frame > WARM_UP + FRAMES) {
            garbage += SpikeDemo.allocatedBytes.getAsLong();
            Arrays.sort(cost);
            Arrays.sort(interval);
            report.accept(f("%d dummies, %s: %.3f ms median, %.3f p95 per frame (matrices %.3f mean); "
                    + "frame %.2f ms median, %.2f p95; "
                            + "garbage %d B per frame (whole game)", drawn, MODES[mode], cost[FRAMES / 2],
                    cost[FRAMES * 95 / 100], matrixSum / FRAMES, interval[FRAMES / 2], interval[FRAMES * 95 / 100],
                    garbage / (FRAMES + 1)));
            frame = 0;
            matrixSum = 0.0;
            if (++mode == MODES.length) {
                showing = true;
            }
        }
    }

    // ---- the ways to animate --------------------------------------------------------------------------------------

    private void crowd(int entity, Actor actor) {
        Animator e = actor.animator;
        if (actor.mode != mode) {
            actor.mode = mode;
            actor.controller.allowSameAnimation = true;
            if (mode == 1 || mode == 3) {
                actor.controller.setAnimation(WALK, -1, 1f, null);
                actor.controller.update(actor.phase);
            }
            if (mode == 3) {
                actor.controller.animate(RUN, -1, 1f, null, 1e6f);   // a fade that lasts the whole measurement
            }
            e.fade = 1e6f;
            e.clip = mode == 4 ? RUN : WALK;
            e.blendClip = mode == 5 ? RUN : null;
            e.blend = 0.3f + 0.02f * actor.index;
            if (mode == 2 || mode == 7) {
                e.fade = 0f;
            }
            if (mode == 7) {
                e.blendClip = RUN;
                AnimationLayer upperBody = world.add(entity, new AnimationLayer("upper"));
                upperBody.clip = SHOOT;
                upperBody.loop = true;
                world.add(entity, new RootMotion());
            }
        }
        switch (mode) {
            case 1, 3 -> actor.controller.update(delta);
            case 2, 4, 5, 7 -> engine.animate(entity, actor.instance, null, true);
            case 6 -> {
                blendWalkRun(actor, 0.3f + 0.02f * actor.index);
                actor.shoot.advance(delta);
                actor.dodge.advance(delta);   // the cost of its root motion; it is not shown here
                rig.sample(actor.shoot.clip, actor.shoot.time, c);
                Rig.blend(a, c, 1f, upper);
                actor.dodge.inPlace(a);
                actor.skin.apply(a);
            }
            default -> { }
        }
    }

    /** Into pose a: both clips at the same part of their stride, which takes a time between theirs. */
    private void blendWalkRun(Actor actor, float run) {
        Rig.Clip w = rig.clips.get(WALK);
        Rig.Clip r = rig.clips.get(RUN);
        float stride = w.duration + (r.duration - w.duration) * run;
        actor.phase = (actor.phase + delta / stride) % 1f;
        rig.sample(w, actor.phase * w.duration, a);
        if (run > 0f) {
            rig.sample(r, actor.phase * r.duration, b);
            Rig.blend(a, b, run, null);
        }
    }

    /** Left to right: walk, half walk half run, run, run + shoot, the same by libGDX, dodge moved by its root. */
    private void show(int entity, Actor actor) {
        Transform t = world.get(entity, Transform.class);
        switch (actor.index) {
            case 0, 1, 2, 3 -> {
                blendWalkRun(actor, Math.min(1f, actor.index * 0.5f));
                if (actor.index == 3) {
                    actor.shoot.advance(delta);
                    rig.sample(actor.shoot.clip, actor.shoot.time, c);
                    Rig.blend(a, c, 1f, upper);
                }
                Rig.apply(a, actor.nodes, actor.instance);
            }
            case 5 -> {
                actor.dodge.advance(delta);
                rig.sample(actor.dodge.clip, actor.dodge.time, a);
                actor.dodge.inPlace(a);
                Rig.apply(a, actor.nodes, actor.instance);
                t.position.z += actor.dodge.dz * t.scale.z;
                if (t.position.z > 2f) {
                    t.teleport(t.position.x, t.position.y, -1f);
                }
            }
            default -> { }
        }
    }

    // ---- the tests ------------------------------------------------------------------------------------------------

    private void test(ModelInstance instance, AnimationController controller) {
        Model model = instance.model;
        long t0 = System.nanoTime();
        rig = new Rig(model);
        double bake = (System.nanoTime() - t0) / 1e6;
        upper = rig.maskFrom("spine");
        a = rig.pose();
        b = rig.pose();
        c = rig.pose();
        Array<Node> nodes = Rig.nodesOf(instance.nodes);
        report.accept(f("Model: %d nodes, %d clips; flat arrays made in %.1f ms", nodes.size, rig.clips.size(), bake));
        report.accept(instances(model));
        report.accept(engineCharacters(model));
        controller.allowSameAnimation = true;
        report.accept(samePose(instance, controller, nodes));
        report.accept(blending(instance, nodes));
        report.accept(layer(instance, nodes));
        report.accept(matrices(model));
        report.accept(rootMotion());
        report.accept(events());
        fullSpeed(model);
        for (Node n : nodes) {
            n.isAnimated = false;
        }
        instance.calculateTransforms();
        controller.paused = true;
    }

    /** What a character costs to make, and how much of it is libGDX's copy of every clip. */
    private static String instances(Model model) {
        for (int i = 0; i < 10; i++) {
            new ModelInstance(model);
        }
        double[] ms = new double[2];
        long[] bytes = new long[2];
        Array<Animation> clips = new Array<>(model.animations);
        for (int round = 0; round < 2; round++) {
            if (round == 1) {
                model.animations.clear();
            }
            long b0 = SpikeDemo.allocatedBytes.getAsLong();
            long t0 = System.nanoTime();
            for (int i = 0; i < CROWD; i++) {
                new ModelInstance(model);
            }
            ms[round] = (System.nanoTime() - t0) / 1e6 / CROWD;
            bytes[round] = (SpikeDemo.allocatedBytes.getAsLong() - b0) / CROWD;
        }
        model.animations.addAll(clips);
        return f("Making a character: %.2f ms and %d KB with its %d clips, %.2f ms and %d KB without them", ms[0],
                bytes[0] / 1024, clips.size, ms[1], bytes[1] / 1024);
    }

    private static Vector3[] positions(Array<Node> nodes) {
        Vector3[] out = new Vector3[nodes.size];
        for (int i = 0; i < out.length; i++) {
            out[i] = nodes.get(i).globalTransform.getTranslation(new Vector3());
        }
        return out;
    }

    private static float furthest(Vector3[] p, Vector3[] q, float[] mask, float wanted) {
        float worst = 0f;
        for (int i = 0; i < p.length; i++) {
            if (mask == null || mask[i] == wanted) {
                worst = Math.max(worst, p[i].dst(q[i]));
            }
        }
        return worst;
    }

    private String samePose(ModelInstance instance, AnimationController controller, Array<Node> nodes) {
        float worst = 0f;
        float distorted = 0f;
        String where = "";
        int compared = 0;
        for (Rig.Clip clip : rig.clips.values()) {
            for (int k = 0; k < 10; k++) {
                float time = clip.duration * (k + 0.37f) / 10f;
                for (Node n : nodes) {
                    n.isAnimated = false;
                }
                controller.paused = false;
                controller.setAnimation(clip.id, 1, 1f, null);
                controller.update(time);
                Vector3[] expected = positions(nodes);
                rig.sample(clip, time, a);
                Rig.apply(a, nodes, instance);
                distorted = Math.max(distorted, furthest(expected, positions(nodes), null, 0f));
                Rig.likeGdx = true;
                rig.sample(clip, time, a);
                Rig.likeGdx = false;
                Rig.apply(a, nodes, instance);
                float d = furthest(expected, positions(nodes), null, 0f);
                compared++;
                if (d > worst) {
                    worst = d;
                    where = clip.id;
                }
            }
        }
        controller.setAnimation((String) null);
        return f("1 Same pose: %d poses of %d clips, bones at most %.5f m from libGDX's (%s) when mixing "
                        + "rotations as it does, %.4f m when normalising them %s", compared, rig.clips.size(), worst,
                where, distorted, worst < 0.001f ? "RIGHT" : "WRONG");
    }

    /** The distance between the toes along the way, at its largest in a stride; run lags walk by {@code lag}. */
    private float stride(ModelInstance instance, Array<Node> nodes, float run, float lag) {
        Rig.Clip w = rig.clips.get(WALK);
        Rig.Clip r = rig.clips.get(RUN);
        Node left = nodes.get(rig.node("toes.l"));
        Node right = nodes.get(rig.node("toes.r"));
        float widest = 0f;
        for (int k = 0; k < 60; k++) {
            float phase = k / 60f;
            rig.sample(w, phase * w.duration, a);
            rig.sample(r, (phase + lag) % 1f * r.duration, b);
            Rig.blend(a, b, run, null);
            Rig.apply(a, nodes, instance);
            widest = Math.max(widest, Math.abs(left.globalTransform.val[14] - right.globalTransform.val[14]));
        }
        return widest;
    }

    /** The speed at which the standing foot of an in-place clip does not slide. */
    private float speed(ModelInstance instance, Array<Node> nodes, String id) {
        Rig.Clip clip = rig.clips.get(id);
        int[] toes = {rig.node("toes.l"), rig.node("toes.r")};
        float sum = 0f;
        int n = 0;
        int steps = 120;
        float ground = Float.MAX_VALUE;
        for (int k = 0; k <= steps; k++) {
            rig.sample(clip, clip.duration * k / steps, a);
            Rig.apply(a, nodes, instance);
            ground = Math.min(ground, Math.min(nodes.get(toes[0]).globalTransform.val[13],
                    nodes.get(toes[1]).globalTransform.val[13]));
        }
        int before = -1;
        float beforeZ = 0f;
        for (int k = 0; k <= steps; k++) {
            rig.sample(clip, clip.duration * k / steps, a);
            Rig.apply(a, nodes, instance);
            float[] l = nodes.get(toes[0]).globalTransform.val;
            float[] r = nodes.get(toes[1]).globalTransform.val;
            int down = l[13] < r[13] ? 0 : 1;
            if (Math.min(l[13], r[13]) > ground + 0.02f) {
                before = -1;   // both feet in the air
                continue;
            }
            float z = down == 0 ? l[14] : r[14];
            if (down == before) {
                sum += (beforeZ - z) * steps / clip.duration;
                n++;
            }
            before = down;
            beforeZ = z;
        }
        return sum / n;
    }

    private String blending(ModelInstance instance, Array<Node> nodes) {
        float walk = stride(instance, nodes, 0f, 0f);
        float run = stride(instance, nodes, 1f, 0f);
        float half = stride(instance, nodes, 0.5f, 0f);
        float bad = stride(instance, nodes, 0.5f, 0.5f);
        boolean right = half > Math.min(walk, run) * 0.9f && half < Math.max(walk, run) * 1.1f;
        return f("2 Blend: stride of the walk %.2f m, of the run %.2f, of half and half %.2f in time and %.2f out of "
                        + "time %s. Speeds without sliding feet: walk %.2f m/s, run %.2f", walk, run, half, bad,
                right ? "RIGHT" : "WRONG", speed(instance, nodes, WALK), speed(instance, nodes, RUN));
    }

    /** What a character costs to make today: an instance without clips, and the engine's first frame with it. */
    private static String engineCharacters(Model model) {
        Array<Animation> clips = new Array<>(model.animations);
        dev.ember3d.assets.internal.ClipSet.of(model);
        model.animations.clear();
        World lab = new World(false);
        AnimationPlayer player = new AnimationPlayer(new DefaultEventBus(false));
        double ms = 0;
        long bytes = 0;
        for (int round = 0; round < 2; round++) {
            int[] entities = new int[CROWD];
            for (int i = 0; i < CROWD; i++) {
                entities[i] = lab.create();
                lab.add(entities[i], new Animator(WALK));
            }
            player.beginFrame(lab, 0.01f, 1f);
            long b0 = SpikeDemo.allocatedBytes.getAsLong();
            long t0 = System.nanoTime();
            for (int i = 0; i < CROWD; i++) {
                player.animate(entities[i], new ModelInstance(model), null, true);
            }
            ms = (System.nanoTime() - t0) / 1e6 / CROWD;
            bytes = (SpikeDemo.allocatedBytes.getAsLong() - b0) / CROWD;
            player.endFrame();
        }
        model.animations.addAll(clips);
        return f("Making a character with the engine: %.2f ms and %d KB, its first pose included", ms, bytes / 1024);
    }

    private Animation upperOnly(ModelInstance instance, Array<Node> nodes) {
        Animation shoot = instance.getAnimation(SHOOT);
        Animation out = new Animation();
        out.id = "upper";
        out.duration = shoot.duration;
        for (NodeAnimation n : shoot.nodeAnimations) {
            if (upper[nodes.indexOf(n.node, true)] > 0f) {
                out.nodeAnimations.add(n);
            }
        }
        return out;
    }

    /** Legs against the plain run; arms against the shot, bone by bone in their parent's space. */
    private String layer(ModelInstance instance, Array<Node> nodes) {
        GdxBlend gdx = new GdxBlend(instance);
        Animation run = instance.getAnimation(RUN);
        Animation shot = upperOnly(instance, nodes);
        float[] legs = new float[2];
        float arms = 0f;
        for (int k = 0; k < 20; k++) {
            float runTime = run.duration * (k + 0.5f) / 20f;
            float shotTime = shot.duration * (k + 0.5f) / 20f;
            rig.sample(rig.clips.get(RUN), runTime, a);
            Rig.apply(a, nodes, instance);
            Vector3[] plain = positions(nodes);
            rig.sample(rig.clips.get(SHOOT), shotTime, c);
            Rig.blend(a, c, 1f, upper);
            Rig.apply(a, nodes, instance);
            legs[0] = Math.max(legs[0], furthest(plain, positions(nodes), upper, 0f));
            for (int i = 0; i < a.r.length; i++) {
                if (upper[i / 4] > 0f) {
                    arms = Math.max(arms, Math.abs(a.r[i] - c.r[i]));
                }
            }
            gdx.two(run, runTime, shot, shotTime);
            legs[1] = Math.max(legs[1], furthest(plain, positions(nodes), upper, 0f));
        }
        return f("3 Layer: legs at most %.4f m from the plain run, arms %.4f from the shot %s. With libGDX's blending "
                + "the legs are up to %.2f m off", legs[0], arms, legs[0] < 1e-4f && arms < 1e-4f ? "RIGHT" : "WRONG",
                legs[1]);
    }

    /** Every bone matrix of every part against libGDX's, for 76 clips. */
    private String matrices(Model model) {
        ModelInstance own = new ModelInstance(model);
        ModelInstance theirs = new ModelInstance(model);
        Array<Node> ownNodes = Rig.nodesOf(own.nodes);
        Array<Node> nodes = Rig.nodesOf(theirs.nodes);
        Rig.Skin skin = new Rig.Skin(rig, own);
        float worst = 0f;
        for (Rig.Clip clip : rig.clips.values()) {
            rig.sample(clip, clip.duration * 0.43f, a);
            skin.apply(a);
            Rig.apply(a, nodes, theirs);
            for (int n = 0; n < nodes.size; n++) {
                for (int p = 0; p < nodes.get(n).parts.size; p++) {
                    Matrix4[] x = ownNodes.get(n).parts.get(p).bones;
                    Matrix4[] y = nodes.get(n).parts.get(p).bones;
                    for (int i = 0; x != null && i < x.length; i++) {
                        for (int k = 0; k < 16; k++) {
                            worst = Math.max(worst, Math.abs(x[i].val[k] - y[i].val[k]));
                        }
                    }
                }
            }
        }
        return f("6 Matrices: %d bone matrices for %d in the model's parts, at most %.6f from libGDX's %s", skin.size(),
                skin.products, worst, worst < 1e-4f ? "RIGHT" : "WRONG");
    }

    private String rootMotion() {
        StringBuilder out = new StringBuilder("4 Root motion, 5 passes at random frame times:");
        boolean right = true;
        RandomXS128 random = new RandomXS128(303L);
        float[] from = new float[3];
        float[] to = new float[3];
        for (String id : new String[] {"Dodge_Forward", "Dodge_Backward", "Dodge_Left", "Dodge_Right"}) {
            float worst = 0f;
            Rig.Clip clip = rig.clips.get(id);
            rig.root(clip, rig.node("root"), 0f, from);
            rig.root(clip, rig.node("root"), clip.duration, to);
            for (int round = 0; round < 50; round++) {
                Rig.Player p = new Rig.Player(rig, id);
                float x = 0f;
                float z = 0f;
                float left = clip.duration * 5f;
                while (left > 0f) {
                    float dt = Math.min(left, 0.001f + random.nextFloat() * (round % 2 == 0 ? 0.03f : 0.7f));
                    p.advance(dt);
                    x += p.dx;
                    z += p.dz;
                    left -= dt;
                }
                // rounding may leave the last pass a hair short of its end
                float wantX = (to[0] - from[0]) * 5f;
                float wantZ = (to[2] - from[2]) * 5f;
                worst = Math.max(worst, (float) Math.hypot(x - wantX, z - wantZ));
            }
            right &= worst < 0.002f;
            out.append(f(" %s (%.2f, %.2f) m a pass, off by %.4f m;", id, to[0] - from[0], to[2] - from[2], worst));
        }
        return out + (right ? " RIGHT" : " WRONG");
    }

    /** Each way to animate 30 characters, over and over without pause, so the processor runs at its full clock. */
    private void fullSpeed(Model model) {
        Actor[] crowd = new Actor[CROWD];
        AnimationController[] one = new AnimationController[CROWD];
        AnimationController[] fade = new AnimationController[CROWD];
        for (int i = 0; i < CROWD; i++) {
            Actor x = new Actor();
            x.index = i;
            x.instance = new ModelInstance(model);
            x.nodes = Rig.nodesOf(x.instance.nodes);
            x.phase = i * 0.137f % 1f;
            x.shoot = new Rig.Player(rig, SHOOT, 0.2f);
            x.dodge = new Rig.Player(rig, DODGE);
            x.skin = new Rig.Skin(rig, x.instance);
            crowd[i] = x;
            one[i] = new AnimationController(new ModelInstance(model));
            one[i].setAnimation(WALK, -1, 1f, null);
            fade[i] = new AnimationController(new ModelInstance(model));
            fade[i].setAnimation(WALK, -1, 1f, null);
            fade[i].animate(RUN, -1, 1f, null, 1e6f);
        }
        delta = 1f / 60f;
        String[] names = {"today: one clip", "today: cross-fade", "blender: one clip", "blender: blend + layer + root "
                + "motion", "the same, libGDX's matrices"};
        float[] times = new float[200];
        for (int way = 0; way < names.length; way++) {
            double matrices = 0;
            for (int round = -300; round < times.length; round++) {
                long t0 = System.nanoTime();
                long m = 0L;
                for (int i = 0; i < CROWD; i++) {
                    Actor x = crowd[i];
                    if (way < 2) {
                        (way == 0 ? one : fade)[i].update(delta);
                        continue;
                    }
                    blendWalkRun(x, way == 2 ? 0f : 0.3f);
                    if (way > 2) {
                        x.shoot.advance(delta);
                        x.dodge.advance(delta);
                        rig.sample(x.shoot.clip, x.shoot.time, c);
                        Rig.blend(a, c, 1f, upper);
                        x.dodge.inPlace(a);
                    }
                    long m0 = System.nanoTime();
                    if (way == 4) {
                        Rig.apply(a, x.nodes, x.instance);
                    } else {
                        x.skin.apply(a);
                    }
                    m += System.nanoTime() - m0;
                }
                if (round >= 0) {
                    times[round] = (System.nanoTime() - t0) / 1e6f;
                    matrices += m / 1e6;
                }
            }
            Arrays.sort(times);
            report.accept(f("Full speed, 30 dummies, %s: %.3f ms median, %.3f p95%s", names[way], times[100],
                    times[190],
                    way < 2 ? "" : f(", of it matrices %.3f", matrices / times.length)));
        }
    }

    private String events() {
        RandomXS128 random = new RandomXS128(5L);
        int wrong = 0;
        int expectedSum = 0;
        for (int round = 0; round < 200; round++) {
            Rig.Player p = new Rig.Player(rig, RUN, 0f, 0.2f, 0.6f, 0.79f);
            float longest = round % 2 == 0 ? 0.034f : 2.5f;   // up to several passes in one frame
            double total = 0;
            for (int s = 0; s < 400; s++) {
                float dt = random.nextFloat() * longest;
                p.advance(dt);
                total += dt;
            }
            for (int i = 0; i < p.marks.length; i++) {
                // passes of the mark in [0, total), from the player's own place in the loop
                int passes = (int) Math.round((total - p.time) / p.clip.duration);
                int expected = passes + (p.marks[i] < p.time ? 1 : 0);
                expectedSum += expected;
                wrong += p.fired[i] == expected ? 0 : 1;
            }
        }
        return f("5 Events: %d expected in 800 counts at random frame times, %d counts wrong %s", expectedSum, wrong,
                wrong == 0 ? "RIGHT" : "WRONG");
    }
}
