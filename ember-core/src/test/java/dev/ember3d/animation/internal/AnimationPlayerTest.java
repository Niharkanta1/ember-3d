package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodeKeyframe;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.animation.AnimationFinished;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Animation playback (F3-026, criteria 1-7) on a model built in code: one node, two clips of one second. Played by the
 * engine's blender (F3-067) here, and by libGDX's controllers in {@link MorphAnimationPlayerTest}.
 */
class AnimationPlayerTest {

    private final World world = new World(true);
    private final DefaultEventBus bus = new DefaultEventBus(false);
    private final AnimationPlayer player = new AnimationPlayer(bus);
    private final List<AnimationFinished> finished = new ArrayList<>();
    private Model model;
    private ModelInstance instance;
    private AnimationController controller;
    private int entity;

    @BeforeEach
    void setUp() {
        bus.onGlobal(AnimationFinished.class, finished::add);
        model = new Model();
        Node bone = node();
        bone.id = "bone";
        model.nodes.add(bone);
        model.animations.add(clip("Move", bone, new Vector3(1f, 0f, 0f)));
        model.animations.add(clip("Up", bone, new Vector3(0f, 1f, 0f)));
        instance = instance(model);
        controller = controller(instance);
        entity = world.create();
    }

    @Test
    void aClipPlaysAndItsStateIsWrittenBack() {
        Animator a = world.add(entity, new Animator("Move"));
        frame(0.5f);
        assertThat(x()).isCloseTo(0.5f, within(1e-4f));
        frame(0.1f);
        assertThat(a.playing).isEqualTo("Move");
        assertThat(a.time).isCloseTo(0.5f, within(1e-4f));   // written before this frame's advance
        assertThat(a.duration).isEqualTo(1f);
        // looping: past the end it wraps
        frame(0.6f);
        assertThat(x()).isCloseTo(0.2f, within(1e-4f));
        assertThat(a.finished).isFalse();
    }

    @Test
    void changingTheClipCrossFadesAndAZeroFadeCuts() {
        Animator a = world.add(entity, new Animator("Move"));
        frame(0.5f);
        a.clip = "Up";
        a.fade = 0.4f;
        frame(0.2f);
        // half-way through the fade both clips weigh in
        assertThat(x()).isGreaterThan(0.05f).isLessThan(0.65f);
        assertThat(y()).isGreaterThan(0.01f).isLessThan(0.2f);
        frame(0.3f);
        frame(0.1f);
        assertThat(x()).isCloseTo(0f, within(1e-4f));
        assertThat(a.playing).isEqualTo("Up");
        a.clip = "Move";
        a.fade = 0f;
        frame(0.1f);
        assertThat(x()).isCloseTo(0.1f, within(1e-4f));
        assertThat(y()).isCloseTo(0f, within(1e-4f));
    }

    @Test
    void speedAndPauseTakeEffectAtOnceAndAPausedGameHoldsThePose() {
        Animator a = world.add(entity, new Animator("Move"));
        a.speed = 2f;
        frame(0.25f);
        assertThat(x()).isCloseTo(0.5f, within(1e-4f));
        a.paused = true;
        frame(0.25f);
        assertThat(x()).isCloseTo(0.5f, within(1e-4f));
        a.paused = false;
        frame(0f);   // the game is paused: delta 0
        assertThat(x()).isCloseTo(0.5f, within(1e-4f));
        a.speed = 1f;
        frame(0.1f);
        assertThat(x()).isCloseTo(0.6f, within(1e-4f));
    }

    @Test
    void aClipThatDoesNotLoopEndsOnceAndHoldsItsLastFrame() {
        Animator a = world.add(entity, new Animator("Move"));
        a.loop = false;
        frame(0.6f);
        frame(0.6f);
        bus.flush();
        assertThat(a.finished).isTrue();
        assertThat(finished).containsExactly(new AnimationFinished(entity, "Move"));
        frame(0.5f);
        frame(0.5f);
        bus.flush();
        assertThat(finished).hasSize(1);
        assertThat(x()).isCloseTo(1f, within(1e-4f));
    }

    @Test
    void restartPlaysTheClipAgainFromItsStart() {
        Animator a = world.add(entity, new Animator("Move"));
        a.loop = false;
        a.fade = 0f;
        frame(1.5f);
        assertThat(a.finished).isTrue();
        a.restart();
        frame(0.25f);
        assertThat(a.finished).isFalse();
        assertThat(x()).isCloseTo(0.25f, within(1e-4f));
        frame(1f);
        bus.flush();
        assertThat(finished).hasSize(2);
    }

    @Test
    void anUnknownClipPlaysNothing() {
        Animator a = world.add(entity, new Animator("Nope"));
        frame(0.5f);
        frame(0.5f);
        assertThat(a.playing).isNull();
        assertThat(controller.current).isNull();
        assertThat(x()).isZero();
        a.clip = "Move";
        frame(0.5f);
        assertThat(x()).isCloseTo(0.5f, within(1e-4f));
    }

    @Test
    void aNewInstanceStartsTheClipAgainAndRecordsAreDropped() {
        Animator a = world.add(entity, new Animator("Move"));
        frame(0.7f);
        instance = instance(model);
        controller = controller(instance);
        frame(0.2f);
        assertThat(x()).isCloseTo(0.2f, within(1e-4f));
        assertThat(player.stateCount()).isEqualTo(1);
        world.remove(entity, Animator.class);
        frame(0.1f);
        assertThat(player.stateCount()).isZero();
        world.add(entity, a);
        frame(0.1f);
        assertThat(player.stateCount()).isEqualTo(1);
        world.destroy(entity);
        player.beginFrame(world, 0f, 1f);
        player.endFrame();
        assertThat(player.stateCount()).isZero();
    }

    /** Whether the blender poses the model; else it has a controller. */
    boolean posed() {
        return true;
    }

    Node node() {
        return new Node();
    }

    NodeAnimation nodeAnimation() {
        return new NodeAnimation();
    }

    ModelInstance instance(Model model) {
        return new ModelInstance(model);
    }

    AnimationController controller(ModelInstance instance) {
        return new AnimationController(instance);
    }

    /** One frame as the world pass runs it: the hook, then the controller advances. */
    private void frame(float delta) {
        assertThat(ClipSet.of(model).posable()).isEqualTo(posed());
        player.beginFrame(world, delta, 1f);
        if (world.isAlive(entity)) {
            player.animate(entity, instance, posed() ? null : controller, true);
        }
        player.endFrame();
        controller.update(delta);
    }

    /** The node's animated translation (libGDX writes the pose into the local transform). */
    private float x() {
        return instance.getNode("bone").localTransform.getTranslation(new Vector3()).x;
    }

    private float y() {
        return instance.getNode("bone").localTransform.getTranslation(new Vector3()).y;
    }

    /** A one-second clip moving the node's translation from 0 to {@code to}. */
    private Animation clip(String id, Node node, Vector3 to) {
        Animation a = new Animation();
        a.id = id;
        a.duration = 1f;
        NodeAnimation na = nodeAnimation();
        na.node = node;
        na.translation = new Array<>();
        na.translation.add(new NodeKeyframe<>(0f, new Vector3()));
        na.translation.add(new NodeKeyframe<>(1f, new Vector3(to)));
        a.nodeAnimations.add(na);
        return a;
    }
}
