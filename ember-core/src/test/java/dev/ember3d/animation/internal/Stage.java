package dev.ember3d.animation.internal;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.animation.RootMotionSystem;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** The dummy in a world with its clip file, stepped and drawn as the engine does it, but without a window. */
final class Stage {

    static final String MODEL = "model.dummy";
    static final String ASM = "asm.hero";

    final World world = new World(true);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final List<AnimationEvent> events = new ArrayList<>();
    final ClipSet set = ClipSet.of(Dummy.model());
    final ModelInstance shown = new ModelInstance(Dummy.model());
    final int hero = world.create();
    final Transform at = world.add(hero, new Transform());
    final Animator animator;
    final AnimationPlayer player;
    JsonValue file;
    JsonValue asm;
    int generation;

    Stage(String clips, String clip) {
        file = clips == null ? null : read(clips);
        Assets assets = assets();
        player = new AnimationPlayer(bus, assets);
        world.add(hero, new Model(MODEL));
        animator = world.add(hero, new Animator(clip));
        world.addSystem(new RootMotionSystem(world, assets, bus));
        world.addSystem(new AnimationStatesSystem(world, assets, bus));
        bus.onGlobal(AnimationEvent.class, events::add);
    }

    /** Puts the rest around {@code clips}: the version and the model. */
    static JsonValue read(String body) {
        return new JsonReader().parse("{ \"version\": 1, \"model\": \"" + MODEL + "\", " + body + " }");
    }

    private Assets assets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "ids" -> file == null ? List.of(MODEL, ASM) : List.of(MODEL, ASM, "anim.dummy");
                    case "type" -> args[0].equals(MODEL) ? "model" : args[0].equals(ASM) ? "asm" : "clips";
                    case "contains", "isLoaded" -> args[0].equals(MODEL) || args[0].equals(ASM)
                            || args[0].equals("anim.dummy");
                    case "path" -> args[0] + ".json";
                    case "generation" -> generation;
                    case "get" -> args[0].equals(MODEL) ? Dummy.asset() : args[0].equals(ASM) ? asm : file;
                    default -> throw new AssertionError(method.getName());
                });
    }

    RootMotion withRootMotion() {
        return world.add(hero, new RootMotion());
    }

    void step(float delta) {
        world.runPhase(Phase.FIXED, new TimeState(delta));
        bus.flush();
    }

    AnimationStates states(String json) {
        asm = new JsonReader().parse(json);
        return world.add(hero, new AnimationStates(ASM));
    }

    /** A frame with the state machine, as a game has it. */
    void update(float delta) {
        world.runPhase(Phase.UPDATE, (Time) Proxy.newProxyInstance(Time.class.getClassLoader(),
                new Class<?>[] {Time.class}, (proxy, method, args) -> method.getReturnType() == boolean.class
                        ? (Object) false : delta));
        frame(delta);
    }

    void frame(float delta) {
        frame(delta, 1f, true);
    }

    void frame(float delta, float alpha, boolean seen) {
        player.beginFrame(world, delta, alpha);
        player.animate(hero, shown, null, seen);
        player.endFrame();
        bus.flush();
    }

    /** The clip's own pose, shown by another instance. */
    ModelInstance pose(String clip, float time) {
        ModelInstance other = new ModelInstance(Dummy.model());
        Pose pose = new Pose();
        pose.sample(set, set.clip(clip), time);
        new Skeleton(set, other).show(pose);
        return other;
    }
}
