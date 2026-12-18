package dev.ember3d.proto.heights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.Animator;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.proto.heights.combat.ShotListener;
import dev.ember3d.proto.heights.combat.ShotSystem;
import dev.ember3d.proto.heights.combat.TargetSystem;
import dev.ember3d.proto.heights.component.Shot;
import dev.ember3d.proto.heights.component.Target;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Shots are points checked by rays each step: none passes through a wall, and a target that is met falls (F3-075). */
class ShotSystemTest implements ShotListener {

    private final HeadlessArea area;
    private final List<String> heard = new ArrayList<>();
    private final Vector3 lastPlace = new Vector3();

    ShotSystemTest() throws Exception {
        area = new HeadlessArea();
        area.world.addSystem(new ShotSystem(area.world, area.physics, this));
        area.world.addSystem(new TargetSystem(area.world));
        area.addPhysicsSystem();
    }

    @AfterEach
    void close() {
        area.close();
    }

    @Test
    void aShotTenTimesFasterThanTheGunsStopsAtTheCratesSide() {
        int shot = shot(new Vector3(-5f, 1f, -13.1f), new Vector3(-300f, 0f, 0f));
        area.step();
        assertThat(heard).containsExactly("missed");
        assertThat(lastPlace.x).isCloseTo(-7.8f, within(0.01f));
        area.step();
        assertThat(area.world.isAlive(shot)).isFalse();
    }

    @Test
    void aShotThatMeetsATargetBringsItDownUntilItsTimeIsOver() {
        int target = area.find("target-floor-1");
        area.world.remove(target, Animator.class);   // no clips to wait for without a window
        shot(new Vector3(-4f, 1.2f, -14f), new Vector3(0f, 0f, 30f));
        area.steps(20);
        assertThat(heard).containsExactly("hit");
        Target t = area.world.get(target, Target.class);
        assertThat(t.standing()).isFalse();
        area.steps(Math.round(t.downSeconds / HeadlessArea.STEP) + 2);
        assertThat(t.standing()).isTrue();
    }

    @Test
    void aShotThatMeetsAFallenTargetIsAMiss() {
        area.world.get(area.find("target-floor-1"), Target.class).downLeft = 2f;
        shot(new Vector3(-4f, 1.2f, -14f), new Vector3(0f, 0f, 30f));
        area.steps(20);
        assertThat(heard).containsExactly("missed");
    }

    @Test
    void aShotThatMeetsNothingIsAMissWhenItsLifeIsOver() {
        int shot = shot(new Vector3(0f, 1f, -10f), new Vector3(0f, 30f, 0f));
        area.steps(Math.round(1.5f / HeadlessArea.STEP) + 2);
        assertThat(heard).containsExactly("missed");
        assertThat(area.world.isAlive(shot)).isFalse();
    }

    private int shot(Vector3 at, Vector3 velocity) {
        int shot = area.world.create();
        area.world.add(shot, new Transform()).position.set(at);
        Shot s = area.world.add(shot, new Shot());
        s.velocity.set(velocity);
        s.shooter = World.NONE;
        return shot;
    }

    @Override
    public void fired(Vector3 origin) {
        heard.add("fired");
    }

    @Override
    public void hit(int target, Vector3 place) {
        heard.add("hit");
        lastPlace.set(place);
    }

    @Override
    public void missed(Vector3 place) {
        heard.add("missed");
        lastPlace.set(place);
    }
}
