package dev.ember3d.proto.heights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.proto.heights.aim.HeightSnap;
import dev.ember3d.proto.heights.combat.ShotListener;
import dev.ember3d.proto.heights.combat.ShotSystem;
import dev.ember3d.proto.heights.component.Shot;
import dev.ember3d.proto.heights.scene.HeightsScene;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The developer's two findings after playing the prototype (F3-075): a target in sight is hit up and down from any
 * height, and the player can drop to a lower floor and walk back up.
 */
class UpAndDownTest implements ShotListener {

    private static final float CONE = 12f;
    private static final float RANGE = 20f;

    private final HeadlessArea area;
    private final HeightSnap snap;
    private final List<String> heard = new ArrayList<>();
    private final Vector3 seen = new Vector3();

    UpAndDownTest() throws Exception {
        area = new HeadlessArea();
        snap = new HeightSnap(area.world, area.physics);
        area.world.addSystem(new ShotSystem(area.world, area.physics, this));
    }

    @AfterEach
    void close() {
        area.close();
    }

    @Test
    void aTargetOnTheFloorIsHitFromTheTerrace() {
        Vector3 gun = new Vector3(4.6f, 2f + 1.2f, 12f);
        int target = snap.find(gun, -1f, 0.15f, CONE, RANGE, World.NONE, seen);
        assertThat(target).isEqualTo(area.find("target-floor-2"));
        fireAt(gun, seen);
        assertThat(heard).containsExactly("hit");
    }

    @Test
    void aTargetOnTheTerraceIsHitFromTheFloorBelowOverTheLip() {
        Vector3 gun = new Vector3(9f, 1.2f, 0.4f);
        int target = snap.find(gun, 0f, 1f, CONE, RANGE, World.NONE, seen);
        assertThat(target).isEqualTo(area.find("target-terrace-1"));
        assertThat(seen.y).as("the chest is behind the lip; the head is seen").isGreaterThan(2f + HeightSnap.CHEST);
        fireAt(gun, seen);
        assertThat(heard).containsExactly("hit");
    }

    @Test
    void thePlayerDropsIntoThePitAndWalksBackUpItsRamp() throws Exception {
        area.world.addSystem(new CharacterControllerSystem(area.world, area.events, new PhysicsCharacters(area.physics)));
        area.addPhysicsSystem();
        int player = area.prefabs.spawn(area.world, HeightsScene.PLAYER_PREFAB, -15f, 0.05f, 3f);
        CharacterController c = area.world.get(player, CharacterController.class);
        Vector3 feet = area.world.get(player, Transform.class).position;
        c.moveZ = 1f;
        while (feet.z < 6f) {
            area.step();
        }
        c.moveZ = 0f;
        area.steps(90);
        assertThat(feet.y).as("on the pit's floor").isCloseTo(-4f, within(0.05f));
        c.moveX = 1f;
        for (int i = 0; i < 12 * 60 && feet.x < 2f; i++) {   // at most 12 s
            area.step();
        }
        assertThat(feet.x).as("up the ramp and on").isGreaterThan(1f);
        assertThat(feet.y).as("on the floor again").isCloseTo(0f, within(0.05f));
        assertThat(area.world.isAlive(player)).isTrue();
    }

    private void fireAt(Vector3 gun, Vector3 point) {
        int shot = area.world.create();
        area.world.add(shot, new Transform()).position.set(gun);
        Shot s = area.world.add(shot, new Shot());
        s.velocity.set(point).sub(gun).nor().scl(30f);   // the gun's speed
        s.shooter = World.NONE;
        area.steps(60);
    }

    @Override
    public void fired(Vector3 origin) {
    }

    @Override
    public void hit(int target, Vector3 place) {
        heard.add("hit");
    }

    @Override
    public void missed(Vector3 place) {
        heard.add("missed");
    }
}
