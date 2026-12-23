package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.GdxInputSource;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The jump and drop buttons (F3-065): {@link CharacterControlsSystem}, and what is logged about wrong components. */
class CharacterControlsTest {

    private static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": {
                "actions": { "jump": ["SPACE"], "drop": ["C"] },
                "axes": { "move": { "left": ["A"], "right": ["D"], "up": ["W"], "down": ["S"] } } } } }
            """;

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultInput input = new DefaultInput(time, events);
    private final GdxInputSource src = input.source();
    private final CharacterController c = new CharacterController();
    private final CharacterControls controls = new CharacterControls();
    private final int hero = world.create();
    private final List<String> logged = new ArrayList<>();

    CharacterControlsTest() {
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        world.setName(hero, "hero");
        world.add(hero, c);
        world.add(hero, controls);
        world.addSystem(new CharacterControlsSystem(world, input, null));
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> {
            if (category.equals("kit.character") && level.ordinal() <= LogLevel.WARN.ordinal()) {
                logged.add(message);
            }
        });
    }

    @AfterEach
    void console() {
        LogConfig.resetToDefaults();
    }

    private void frame() {
        input.beginFrame();
        world.runPhase(Phase.INPUT, time);
    }

    @Test
    void aPressIsKeptUntilAStepTakesIt() {
        world.add(hero, new Jump());
        src.keyDown(Keys.SPACE);
        frame();
        assertThat(c.jumpAsked).isTrue();
        assertThat(c.jumpHeld).isTrue();
        src.keyUp(Keys.SPACE);
        frame();
        assertThat(c.jumpAsked).as("no step has run").isTrue();
        assertThat(c.jumpHeld).isFalse();
    }

    @Test
    void itWalksAndFacesWhereItsEyesLook() {   // F3-127, criterion 1
        World seen = new World(false);
        PerspectiveCamera camera = new PerspectiveCamera();
        camera.direction.set(1f, 0f, 0f);   // yaw 90
        seen.addSystem(new CharacterControlsSystem(seen, input, camera));
        int body = seen.create();
        seen.add(body, c);
        seen.add(body, controls);
        FirstPersonCamera eyes = seen.add(seen.create(), new FirstPersonCamera());
        eyes.yaw = 90f;
        eyes.target = seen.ref(body);
        src.keyDown(Keys.W);
        input.beginFrame();
        seen.runPhase(Phase.INPUT, time);
        assertThat(c.moveX).isCloseTo(1f, within(1e-3f));
        assertThat(c.moveZ).isCloseTo(0f, within(1e-3f));
        assertThat(c.faceX).isCloseTo(1f, within(1e-3f));
        assertThat(c.faceZ).isCloseTo(0f, within(1e-3f));
    }

    @Test
    void crouchingIsHeldOrSwitched() {   // F3-127
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS.replace("\"drop\"", "\"crouch\"")),
                "input.json"));
        Crouch crouch = world.add(hero, new Crouch());
        Intent intent = world.add(hero, new Intent());
        src.keyDown(Keys.C);
        frame();
        assertThat(intent.crouch).isTrue();
        src.keyUp(Keys.C);
        frame();
        assertThat(intent.crouch).isFalse();
        crouch.toggle = true;
        src.keyDown(Keys.C);
        frame();
        src.keyUp(Keys.C);
        frame();
        assertThat(intent.crouch).as("still down").isTrue();
        src.keyDown(Keys.C);
        frame();
        assertThat(intent.crouch).isFalse();
    }

    @Test
    void anIntentGetsItInstead() {
        world.add(hero, new WallMoves());
        Intent intent = world.add(hero, new Intent());
        src.keyDown(Keys.SPACE);
        src.keyDown(Keys.C);
        frame();
        assertThat(intent.jump && intent.jumpHeld && intent.drop).isTrue();
        assertThat(c.jumpAsked || c.dropAsked).isFalse();
    }

    @Test
    void inASideViewDownAndJumpDrops() {
        world.add(hero, new Jump());
        controls.sideAxis.set(1f, 0f, 0f);
        c.grounded = true;
        src.keyDown(Keys.S);
        src.keyDown(Keys.SPACE);
        frame();
        assertThat(c.jumpAsked).isFalse();
        assertThat(c.dropAsked).isTrue();
        assertThat(c.stickY).isEqualTo(-1f);
        c.dropAsked = false;
        controls.sideAxis.setZero();
        src.keyUp(Keys.SPACE);
        frame();
        src.keyDown(Keys.SPACE);
        frame();
        assertThat(c.jumpAsked).as("seen from elsewhere down is a direction").isTrue();
        assertThat(c.stickY).isZero();
    }

    @Test
    void lockedItDoesNothing() {
        world.add(hero, new Jump());
        controls.locked = true;
        src.keyDown(Keys.SPACE);
        src.keyDown(Keys.C);
        frame();
        assertThat(c.jumpAsked || c.jumpHeld || c.dropAsked).isFalse();
    }

    @Test
    void busyItDoesNothing() {
        world.add(hero, new Jump());
        world.add(hero, new Busy());
        controls.sideAxis.set(1f, 0f, 0f);
        src.keyDown(Keys.SPACE);
        src.keyDown(Keys.D);
        frame();
        assertThat(c.jumpAsked || c.moveX != 0f || c.moveZ != 0f).isFalse();
        world.remove(hero, Busy.class);
        frame();
        assertThat(c.moveX).as("the key is still held").isEqualTo(1f);
    }

    @Test
    void anUnknownActionIsToldOnceWithTheOnesThereAre() {
        world.add(hero, new Jump()).action = "hop";
        controls.dropAction = "fall";
        frame();
        frame();
        assertThat(logged).hasSize(1);
        assertThat(logged.get(0)).contains("hero").contains("hop").contains("jump, drop");
    }

    @Test
    void wrongComponentsAreToldOnce() {
        world.addSystem(new CharacterControllerSystem(world, events, new FlatGround(world)));
        Jump jump = world.add(hero, new Jump());
        jump.minHeight = 2f;
        jump.coyote = -1f;
        int box = world.create();
        world.setName(box, "box");
        world.add(box, new WallMoves());
        world.add(box, new LedgeGrab()).hang = Float.NaN;
        world.runPhase(Phase.FIXED, time);
        world.runPhase(Phase.FIXED, time);
        assertThat(logged).anyMatch(m -> m.contains("hero") && m.contains("minHeight is 2.0"))
                .anyMatch(m -> m.contains("Jump.coyote is -1.0"))
                .anyMatch(m -> m.contains("box") && m.contains("WallMoves and no CharacterController"))
                .anyMatch(m -> m.contains("LedgeGrab and no CharacterController"))
                .anyMatch(m -> m.contains("LedgeGrab.hang is NaN"));
        assertThat(logged).hasSize(5);
    }
}
