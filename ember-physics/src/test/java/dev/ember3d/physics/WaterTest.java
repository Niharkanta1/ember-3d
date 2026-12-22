package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.sun.management.ThreadMXBean;
import dev.ember3d.debug.DebugOverlay;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Bodies in water (F3-082). */
class WaterTest {

    /** Water 3 m deep with its level at y = 0. */
    private static int pond(Scene s, float halfX, float halfZ) {
        int e = s.world.create();
        s.world.add(e, new dev.ember3d.ecs.Transform()).teleport(0f, -1.5f, 0f);
        s.world.add(e, new Water()).halfExtents.set(halfX, 1.5f, halfZ);
        return e;
    }

    private static int bottom(Scene s) {
        return s.add(Scene.box(RigidBody.Type.STATIC, 40f, 0.5f, 40f), 0f, -3.5f, 0f);
    }

    private static RigidBody wood(RigidBody body) {
        body.density = 500f;
        return body;
    }

    @Test
    void eightPropsDroppedIntoDeepWaterFloatAtRestAndSleep() {
        try (Scene s = new Scene()) {
            bottom(s);
            pond(s, 16f, 16f);
            int[] props = new int[8];
            for (int i = 0; i < 8; i++) {
                RigidBody body = i % 2 == 0 ? Scene.crate() : Scene.box(RigidBody.Type.DYNAMIC, 0.5f, 0.5f, 0.5f);
                props[i] = s.add(wood(body), (i - 4) * 2f, 1.5f, 0f);
            }
            s.seconds(6f);
            for (int prop : props) {
                // half as dense as water: half under
                assertThat(s.at(prop).position.y).isCloseTo(0f, within(0.05f));
                Vector3 before = new Vector3(s.at(prop).position);
                s.seconds(1f);
                assertThat(s.at(prop).position.dst(before)).isLessThan(0.02f);
            }
            s.seconds(3f);
            for (int prop : props) {
                assertThat(s.physics.isAwake(prop)).isFalse();
            }
        }
    }

    @Test
    void whatIsHeavierThanWaterSinksAndWhatLeansOverTheEdgeIsLiftedByItsPartOnly() {
        try (Scene s = new Scene()) {
            bottom(s);
            pond(s, 4f, 4f);
            RigidBody iron = Scene.crate();
            iron.density = 3000f;
            int sinks = s.add(iron, 0f, 0.5f, 0f);
            int beside = s.add(wood(Scene.crate()), 8f, 0.5f, 0f);
            s.seconds(6f);
            assertThat(s.at(sinks).position.y).isCloseTo(-2.7f, within(0.05f));
            assertThat(s.at(beside).position.y).as("beside the water").isCloseTo(-2.7f, within(0.05f));
        }
    }

    /** The lakes of a terrain fill their box only where it says so (F3-115). */
    @Test
    void waterThatFillsAPartOfItsBoxCountsOnlyThere() {
        try (Scene s = new Scene()) {
            bottom(s);
            int e = s.world.create();
            s.world.add(e, new dev.ember3d.ecs.Transform()).teleport(0f, -1.5f, 0f);
            new BodyWord().applyWater(s.world, e, new Vector3(8f, 1.5f, 4f), new boolean[] {true, false}, 2, 1.2f);
            int in = s.add(wood(Scene.crate()), -4f, 0.5f, 0f);
            int out = s.add(wood(Scene.crate()), 4f, 0.5f, 0f);
            s.seconds(6f);
            assertThat(s.at(in).position.y).isCloseTo(0f, within(0.05f));
            assertThat(s.at(out).position.y).isCloseTo(-2.7f, within(0.05f));
            WaterHit hit = new WaterHit();
            assertThat(s.physics.waterAt(-1f, -2f, 0f, hit)).isTrue();
            assertThat(hit.depth).isCloseTo(2f, within(0.001f));
            assertThat(s.physics.waterAt(1f, -2f, 0f, hit)).isFalse();
        }
    }

    @Test
    void aCurrentCarriesAFloatingCrateDownstream() {
        try (Scene s = new Scene()) {
            bottom(s);
            int pond = pond(s, 30f, 4f);
            s.world.get(pond, Water.class).flow.set(1f, 0f, 0f);
            int crate = s.add(wood(Scene.crate()), -10f, 0.1f, 0f);
            s.seconds(6f);
            float x = s.at(crate).position.x;
            s.seconds(4f);
            assertThat((s.at(crate).position.x - x) / 4f).as("m/s").isBetween(0.8f, 1.02f);
            assertThat(s.at(crate).position.y).isCloseTo(0f, within(0.06f));
        }
    }

    @Test
    void enteringAndLeavingAreSentOnce() {
        try (Scene s = Scene.withEvents()) {
            bottom(s);
            int pond = pond(s, 16f, 16f);
            pond(s, 16f, 16f);   // the same place again: still one entry
            int crate = s.add(wood(Scene.crate()), 0f, 2f, 0f);
            s.seconds(8f);
            assertThat(s.sent.stream().filter(e -> e instanceof LeftWater)).isEmpty();
            assertThat(s.sent).filteredOn(e -> e instanceof EnteredWater).hasSize(1).first()
                    .satisfies(e -> {
                        EnteredWater in = (EnteredWater) e;
                        assertThat(in.entity()).isEqualTo(crate);
                        assertThat(in.speed()).as("fell 1.7 m").isCloseTo(5.8f, within(0.3f));
                    });
            assertThat(s.physics.isAwake(crate)).isFalse();
            s.physics.refresh(crate);
            s.steps(2);
            assertThat(s.sent).filteredOn(e -> e instanceof EnteredWater).as("made anew in the water").hasSize(1);
            s.at(crate).teleport(0f, 5f, 0f);
            s.steps(2);
            assertThat(s.sent).filteredOn(e -> e instanceof LeftWater).containsExactly(new LeftWater(crate));
            s.seconds(4f);
            assertThat(s.sent).filteredOn(e -> e instanceof EnteredWater).hasSize(2);
            assertThat(s.world.isAlive(pond)).isTrue();
        }
    }

    @Test
    void whatFloatsFallsWhenItsWaterGoes() {
        try (Scene s = Scene.withEvents()) {
            bottom(s);
            int pond = pond(s, 16f, 16f);
            int crate = s.add(wood(Scene.crate()), 0f, 0.1f, 0f);
            s.seconds(8f);
            assertThat(s.physics.isAwake(crate)).isFalse();
            s.world.get(pond, Water.class).halfExtents.y = 1.3f;   // the level is 0.2 m lower
            s.seconds(6f);
            assertThat(s.at(crate).position.y).isCloseTo(-0.2f, within(0.05f));
            s.world.destroy(pond);
            s.seconds(3f);
            assertThat(s.at(crate).position.y).isCloseTo(-2.7f, within(0.05f));
            assertThat(s.sent).filteredOn(e -> e instanceof LeftWater).hasSize(1);
        }
    }

    @Test
    void waterAtTellsLevelDepthAndFlow() {
        try (Scene s = new Scene()) {
            int pond = pond(s, 4f, 4f);
            s.world.get(pond, Water.class).flow.set(0f, 0f, 2f);
            bottom(s);
            s.steps(1);
            WaterHit hit = new WaterHit();
            assertThat(s.physics.waterAt(1f, -0.7f, 1f, hit)).isTrue();
            assertThat(hit.water).isEqualTo(pond);
            assertThat(hit.level).isEqualTo(0f);
            assertThat(hit.depth).isCloseTo(0.7f, within(1e-5f));
            assertThat(hit.flow).isEqualTo(new Vector3(0f, 0f, 2f));
            assertThat(s.physics.waterAt(1f, 0.1f, 1f, hit)).as("above").isFalse();
            assertThat(s.physics.waterAt(5f, -0.7f, 1f, hit)).as("beside").isFalse();
            assertThat(s.physics.waterAt(1f, -4f, 1f, hit)).as("under").isFalse();
            assertThat(s.physics.waterOver(1f, -4f, 0f, 1f, hit)).isTrue();
            assertThat(hit.depth).isCloseTo(4f, within(1e-5f));
        }
    }

    @Test
    void aMapPlacesItAndTheEditorDrawsIt() {
        try (Models models = new Models(); Scene s = models.scene()) {
            bottom(s);
            models.loader().loadData(s.world, "map.x", new JsonReader().parse("""
                    { "version": 1, "objects": [ { "name": "pond", "position": [12, 1.0, -4], "set": {
                      "Water.halfExtents": [6, 1.5, 4], "Water.deep": 0.7, "Water.flow": [0, 0, 1] } } ] }"""));
            s.steps(1);
            WaterHit hit = new WaterHit();
            assertThat(s.physics.waterAt(8f, 2f, -2f, hit)).isTrue();
            assertThat(hit.level).isEqualTo(2.5f);
            Water pond = s.world.get(hit.water, Water.class);
            assertThat(pond.deep).isEqualTo(0.7f);
            DebugOverlay debug = new DebugOverlay(true, true);
            assertThat(new WaterDrawing().draw(s.world, hit.water, pond, models.assets, debug)).isNull();
            assertThat(debug.segmentCount()).as("a box and a cross").isEqualTo(14);
            pond.halfExtents.x = 0f;
            assertThat(new WaterDrawing().draw(s.world, hit.water, pond, models.assets, debug)).contains("above 0");
        }
    }

    @Test
    void floatingMakesNoGarbage() {
        try (Scene s = Scene.withEvents()) {
            bottom(s);
            s.world.get(pond(s, 38f, 38f), Water.class).flow.set(0.3f, 0f, 0f);   // so that they stay awake
            for (int i = 0; i < 30; i++) {
                s.add(wood(Scene.crate()), (i % 6 - 3) * 2f, 0f, (i / 6 - 2) * 2f);
            }
            s.steps(60);
            ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            long least = Long.MAX_VALUE;
            for (int round = 0; round < 30; round++) {
                long start = thread.getThreadAllocatedBytes(id);
                for (int i = 0; i < 10; i++) {
                    s.physics.step(Scene.STEP);
                }
                least = Math.min(least, thread.getThreadAllocatedBytes(id) - start);
            }
            assertThat(s.physics.awakeCount()).isEqualTo(30);
            assertThat(least).as("bytes in 10 steps").isLessThan(100L);
        }
    }

    @Test
    void misuseExplainsItself() {
        try (Scene s = new Scene(); LogCapture log = LogCapture.start()) {
            int floor = bottom(s);
            s.world.add(floor, new Water());
            s.steps(3);
            assertThat(log.messages()).singleElement().asString().contains("gets no water: it has a RigidBody too");
            int pond = pond(s, -1f, 2f);
            s.world.setName(pond, "pond");
            assertThatThrownBy(() -> s.steps(1)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("(pond): Water.halfExtents is (-1.0,1.5,2.0)");
            s.world.destroy(pond);
        }
    }
}
