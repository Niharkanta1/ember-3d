package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.LogConfig;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.InputCapture;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The follow rig (F3-066, criteria 1, 3 and 9) with real input events and a probe whose room the test sets. */
class FollowCameraTest {

    private static final double FRAME = 1.0 / 60.0;
    private static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": { "actions": { "jump": ["SPACE"] }, "axes": {
                  "look": { "left": ["LEFT"], "right": ["RIGHT"], "up": ["UP"], "down": ["DOWN"] } } },
                "menu": { "actions": { "back": ["ESCAPE"] } } } }
            """;

    private final CameraHarness h = new CameraHarness();
    private final int hero = h.target(0f, 0f, 0f);
    private final FollowCamera rig;
    private float room = Float.MAX_VALUE;

    FollowCameraTest() {
        h.input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        rig = h.world.add(h.world.create(), new FollowCamera());
        rig.target = h.ref(hero);
        h.world.addSystem(new FollowCameraSystem(h.world, h.camera, h.time, h.input,
                (from, direction, distance, radius, mask, ignore) -> {
                    assertThat(ignore).isIn(hero, dev.ember3d.ecs.World.NONE);
                    assertThat(direction.len()).isCloseTo(1f, within(1e-4f));
                    return Math.min(distance, Math.max(0f, room - radius));
                }));
    }

    private void drag(int fromX, int byX, int byY) {
        h.source.touchDown(fromX, 300, 0, Buttons.LEFT);
        h.frame(FRAME);
        h.source.touchDragged(fromX + byX, 300 + byY, 0);
        h.frame(FRAME);
        h.source.touchUp(fromX + byX, 300 + byY, 0, Buttons.LEFT);
        h.frame(FRAME);
    }

    @Test
    void itLooksAtTheHeadFromBehind() {
        h.frame(FRAME);
        assertThat(h.lookedAt(5f).epsilonEquals(new Vector3(0f, 1.4f, 0f), 1e-3f)).isTrue();
        assertThat(h.camera.position.z).isNegative();
        assertThat(h.camera.position.y).isCloseTo(1.4f + 5f * MathUtils.sinDeg(15f), within(1e-3f));
        assertThat(rig.actualDistance).isEqualTo(5f);
    }

    @Test
    void theOffsetIsTurnedWithTheView() {
        rig.focusOffset.set(0.5f, 1.4f, 0.2f);
        rig.yaw = 90f;   // looks along +X: ahead is +X, left is -Z
        h.frame(FRAME);
        assertThat(rig.focus.epsilonEquals(new Vector3(0.2f, 1.4f, -0.5f), 1e-4f)).isTrue();
    }

    @Test
    void stickAndFingerTurnItAndThePitchKeepsItsLimits() {
        h.source.keyDown(com.badlogic.gdx.Input.Keys.RIGHT);
        h.frames(30, FRAME);
        assertThat(rig.yaw).isCloseTo(-80f, within(3f));
        assertThat(h.camera.direction.x).as("to the right, which is -X").isNegative();
        h.source.keyUp(com.badlogic.gdx.Input.Keys.RIGHT);
        h.source.keyDown(com.badlogic.gdx.Input.Keys.UP);
        h.frames(120, FRAME);
        assertThat(rig.pitch).as("looking up, from below").isEqualTo(-30f);
        h.source.keyUp(com.badlogic.gdx.Input.Keys.UP);
        h.source.keyDown(com.badlogic.gdx.Input.Keys.DOWN);
        h.frames(120, FRAME);
        assertThat(rig.pitch).isEqualTo(70f);
        h.source.keyUp(com.badlogic.gdx.Input.Keys.DOWN);
        h.frame(FRAME);

        float yaw = rig.yaw;
        drag(900, 50, -40);
        assertThat(rig.yaw).isCloseTo(yaw - 10f, within(1e-3f));
        assertThat(rig.pitch).isCloseTo(62f, within(1e-3f));
        drag(300, 50, -40);
        assertThat(rig.yaw).as("the left half is for walking").isCloseTo(yaw - 10f, within(1e-3f));
        rig.invertPitch = true;
        drag(900, 0, -40);
        assertThat(rig.pitch).as("inverted, the same finger brings it back").isCloseTo(70f, within(1e-3f));
    }

    @Test
    void withoutAMouseCatchingItLeavesTheFingersAsTheyAre() {
        h.source.setMouseButtons(false);   // Android
        h.input.setMouseCaught(true);
        h.frame(FRAME);
        drag(300, 50, -40);
        assertThat(rig.yaw).as("the finger on the stick").isZero();
        assertThat(rig.pitch).isEqualTo(15f);
        drag(900, 50, -40);
        assertThat(rig.yaw).as("the finger on the right").isCloseTo(-10f, within(1e-3f));
    }

    @Test
    void theCaughtMouseTurnsItAndAMenuLetsItGo() {
        h.frame(FRAME);
        h.source.mouseMoved(400, 400);
        h.frame(FRAME);
        assertThat(rig.yaw).as("free, it only points").isZero();
        h.input.setMouseCaught(true);
        h.source.mouseMoved(900, 100);   // catching it may move it
        h.source.mouseMoved(910, 120);
        h.frame(FRAME);
        assertThat(rig.yaw).isCloseTo(-2f, within(1e-4f));
        assertThat(rig.pitch).isCloseTo(19f, within(1e-4f));
        h.frame(FRAME);
        assertThat(rig.yaw).isCloseTo(-2f, within(1e-4f));

        h.input.pushContext("menu");
        h.frame(FRAME);
        h.source.mouseMoved(700, 100);
        h.frame(FRAME);
        assertThat(rig.yaw).isCloseTo(-2f, within(1e-4f));
        h.input.popContext();
        h.frame(FRAME);
        h.source.mouseMoved(700, 100);
        h.source.mouseMoved(690, 100);
        h.frame(FRAME);
        assertThat(rig.yaw).as("caught again").isCloseTo(0f, within(1e-4f));

        h.input.setCapture(new InputCapture() {
            @Override
            public boolean capturesKeyboard() {
                return false;
            }

            @Override
            public boolean capturesPointer() {
                return true;
            }
        });
        h.frame(FRAME);
        h.source.mouseMoved(500, 100);
        h.frame(FRAME);
        assertThat(rig.yaw).isCloseTo(0f, within(1e-4f));
    }

    /** The target runs so fast, for so long. */
    private void run(float vx, float vz, float seconds) {
        Vector3 at = h.world.get(hero, dev.ember3d.ecs.Transform.class).position;
        for (int i = 0; i < Math.round(seconds * 60f); i++) {
            h.move(hero, at.x + vx / 60f, 0f, at.z + vz / 60f);
            h.frame(FRAME);
        }
    }

    @Test
    void itReturnsBehindARunnerOnceThePlayerLetsItBe() {
        drag(900, 50, 0);
        assertThat(rig.yaw).isCloseTo(-10f, within(1e-3f));
        run(4f, 0f, 1.3f);
        assertThat(rig.returning).isFalse();
        assertThat(rig.yaw).isCloseTo(-10f, within(1e-3f));
        float before = rig.yaw;
        float most = 0f;
        for (int i = 0; i < 180; i++) {
            run(4f, 0f, 1f / 60f);
            most = Math.max(most, rig.yaw - before);
            before = rig.yaw;
        }
        assertThat(rig.returning).isTrue();
        assertThat(rig.yaw).isCloseTo(90f, within(1f));
        assertThat(most).isLessThanOrEqualTo(90f / 60f + 1e-3f);
        drag(900, 50, 0);
        assertThat(rig.returning).as("the player has it").isFalse();
    }

    @Test
    void itTurnsAroundWhenTheRunnerComesTowardsIt() {
        h.frames(120, FRAME);
        run(0.01f, -4f, 4f);
        assertThat(Math.abs(CameraPose.wrap(rig.yaw))).isGreaterThan(178f);
    }

    @Test
    void aRideOrStandingDoesNotTurnIt() {
        rig.targetCarried.set(4f, 0f, 0f);
        run(4f, 0f, 4f);
        assertThat(rig.yaw).isZero();
        rig.targetCarried.setZero();
        h.frames(300, FRAME);
        assertThat(rig.yaw).isZero();
        rig.returnSpeed = 0f;
        run(4f, 0f, 4f);
        assertThat(rig.yaw).isZero();
    }

    @Test
    void aWallBringsItInAtOnceAndLetsItOutGently() {
        h.frame(FRAME);
        room = 2f;
        h.frame(FRAME);
        assertThat(rig.actualDistance).isCloseTo(1.75f, within(1e-4f));
        room = Float.MAX_VALUE;
        float before = rig.actualDistance;
        for (int i = 0; i < 240; i++) {
            h.frame(FRAME);
            assertThat(rig.actualDistance - before).isBetween(0f, 0.3f);
            before = rig.actualDistance;
        }
        assertThat(rig.actualDistance).isEqualTo(5f);
    }

    @Test
    void closeUpItHidesTheTargetAndWhatItHolds() {
        Model body = h.world.add(hero, new Model("hero"));
        int hand = h.target(0f, 0f, 0f);
        h.world.transforms().setParent(hand, hero);
        Model sword = h.world.add(hand, new Model("sword"));
        int wing = h.target(0f, 0f, 0f);
        h.world.transforms().setParent(wing, hand);
        Model invisible = h.world.add(wing, new Model("wing"));
        invisible.visible = false;
        h.frame(FRAME);
        assertThat(body.visible).isTrue();
        room = 1f;
        h.frame(FRAME);
        assertThat(body.visible || sword.visible).isFalse();
        room = 1.2f;
        h.frames(60, FRAME);
        assertThat(body.visible).as("0.95 m away: not back and forth").isFalse();
        room = Float.MAX_VALUE;
        h.frames(60, FRAME);
        assertThat(body.visible && sword.visible).isTrue();
        assertThat(invisible.visible).as("the game hid this one").isFalse();
        room = 1f;
        h.frame(FRAME);
        rig.enabled = false;
        h.frame(FRAME);
        assertThat(body.visible).isTrue();
    }

    @Test
    void aTargetThatIsPutElsewhereIsFollowedAtOnceAndOneThatDiesIsNot() {
        h.frame(FRAME);
        h.move(hero, 50f, 0f, 0f);
        h.frame(FRAME);
        assertThat(rig.focus.epsilonEquals(new Vector3(50f, 1.4f, 0f), 1e-4f)).isTrue();
        h.world.destroy(hero);
        h.frames(3, FRAME);
        assertThat(rig.focus.epsilonEquals(new Vector3(50f, 1.4f, 0f), 1e-4f)).isTrue();
    }

    @Test
    void unevenFramesDoNotShakeASteadyTarget() {
        rig.returnSpeed = 0f;
        Vector3 at = new Vector3();
        double[] frames = {1.0 / 60, 1.0 / 45, 1.0 / 90, 1.0 / 30, 1.0 / 144};
        float least = Float.MAX_VALUE;
        float most = 0f;
        for (int i = 0; i < 600; i++) {
            double frame = frames[i % frames.length];
            at.x += 4f * Math.round(frame * 1e9) / 1e9f;
            h.move(hero, at.x, 0f, 0f);
            h.frame(frame);
            if (i > 200) {
                least = Math.min(least, at.x - rig.focus.x);
                most = Math.max(most, at.x - rig.focus.x);
            }
        }
        assertThat(most - least).isLessThan(1e-3f);
        assertThat(most).isCloseTo(4f / 12f, within(0.01f));
    }

    @Test
    void wrongValuesAndAMissingAxisAreToldOnce() {
        List<String> logged = new ArrayList<>();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> {
            if (category.equals("camera")) {
                logged.add(message);
            }
        });
        try {
            rig.lookAxis = "turn";
            rig.distance = 0.1f;
            rig.minPitch = 80f;
            h.frames(5, FRAME);
        } finally {
            LogConfig.resetToDefaults();
        }
        assertThat(logged).hasSize(2);
        assertThat(logged).anyMatch(m -> m.contains("turn") && m.contains("look"))
                .anyMatch(m -> m.contains("minPitch must be below maxPitch"));
        assertThat(rig.actualDistance).isEqualTo(0.8f);
    }
}
