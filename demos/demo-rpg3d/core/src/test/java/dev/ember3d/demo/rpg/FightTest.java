package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.save.SaveData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Blows, the shield, dodging, arrows and what stays when the player goes away (F3-137). */
class FightTest extends PlayedPlace {

    /** In the start room, where nobody is. */
    private static final float X = 30f;
    private static final float Z = 38.5f;

    /** Steps until whoever was hit stands again. */
    private static final int REELS = 160;

    private int foe;
    private Intent wish;
    private Fighter player;

    FightTest() throws Exception {
    }

    @BeforeEach
    void inTheCrypt() throws InterruptedException {
        open("map.crypt", 12f);
        wish = world.get(place.player, Intent.class);
        player = world.get(place.player, Fighter.class);
    }

    @Test
    void aSwordHurtsWhoStandsBeforeIt() {
        meet("bones", 2.6f);
        world.remove(foe, Brain.class);      // or its own blow stops the player's
        world.remove(foe, Walker.class);
        world.get(foe, Transform.class).teleport(X, 0f, Z - 0.3f);
        steps(REELS);
        place.story.give("sword", 1);
        place.story.gear.equip(place.player, "sword");
        step();
        int before = health(foe);
        player.strike = true;
        steps(60);
        assertThat(before - health(foe)).as("one blow hurts once").isEqualTo(player.damage);
        assertThat(player.damage).isGreaterThan(1);
    }

    @Test
    void theShieldKeepsOffWhatComesFromTheFront() {
        meet("bones", 1.3f);
        for (int i = 0; i < 300; i++) {
            player.block = true;
            step();
        }
        assertThat(world.get(foe, Fighter.class).blows).as("it struck").isGreaterThan(0);
        assertThat(health(place.player)).isEqualTo(20);
        player.block = false;
        steps(200);
        assertThat(health(place.player)).as("without it").isLessThan(20);
    }

    @Test
    void whoWasWoundedIsSoAfterLoading() throws InterruptedException {
        meet("bones", 6f);
        Health h = world.get(foe, Health.class);
        h.current = h.max - 2;
        int left = h.current;
        load(place.save());
        assertThat(health(place.level.find("bones"))).as("the wounded one").isEqualTo(left);
        int other = place.level.find("bones-2");
        assertThat(health(other)).as("another").isEqualTo(world.get(other, Health.class).max);
    }

    @Test
    void nothingHurtsDuringADodge() {
        Vector3 from = new Vector3(place.at(place.player));
        player.dodge = true;
        steps(3);
        assertThat(world.get(place.player, Health.class).invulnerableLeft).isGreaterThan(0.2f);
        steps(30);
        assertThat(place.at(place.player).dst(from)).isBetween(2f, 4.2f);
        assertThat(player.act).isEqualTo(Fighter.Act.READY);
    }

    @Test
    void anArmourTakesSomeOfEachBlowButNotAll() {
        meet("bones", 1.3f);
        place.story.give("coat", 1);
        place.story.gear.equip(place.player, "coat");
        steps(1);
        assertThat(place.fights.armour).isGreaterThan(0);
        while (health(place.player) == 20 && world.get(foe, Fighter.class).blows < 6) {
            step();
        }
        assertThat(20 - health(place.player)).isEqualTo(Math.max(1, 2 - place.fights.armour));
    }

    @Test
    void theBowNeedsArrowsAndHits() {
        meet("bones", 5f);
        place.story.give("bow", 1);
        place.story.gear.equip(place.player, "bow");
        steps(1);
        player.strike = true;
        steps(40);
        assertThat(told).contains(new dev.ember3d.i18n.Strings(assets, events, "en", true).get("noArrows"));
        place.story.give("arrow", 2);
        int before = health(foe);
        player.strike = true;
        steps(60);
        assertThat(place.story.count("arrow")).isOne();
        assertThat(health(foe)).isLessThan(before);
    }

    @Test
    void anArcherShootsFromAfar() {
        meet("bones-archer", 5f);
        steps(300);
        assertThat(health(place.player)).isLessThan(20);
        assertThat(place.at(foe).dst(place.at(place.player))).as("it keeps its distance").isGreaterThan(3f);
    }

    @Test
    void whoHasFallenStaysAway() throws InterruptedException {
        meet("bones-7", 2f);
        int all = place.foes.alive.size;
        place.health.damage(foe, 99, place.player, 0f, 0f, 0f);
        steps(3);
        assertThat(place.foes.alive.size).isEqualTo(all - 1);
        steps(420);
        assertThat(world.isAlive(foe)).as("it lies for a while, then it is gone").isFalse();
        open("map.crypt", SaveData.parse(place.save().toJson()), "player");
        assertThat(place.level.find("bones-7") == dev.ember3d.ecs.World.NONE
                || !world.isAlive(place.level.find("bones-7"))).isTrue();
        assertThat(place.foes.alive.size).isEqualTo(all - 1);
    }

    private int health(int entity) {
        return world.get(entity, Health.class).current;
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) {
            step();
        }
    }

    /** Puts somebody so far before the player, both looking at each other. */
    private void meet(String name, float far) {
        foe = place.level.find(name);
        world.get(place.player, Transform.class).teleport(X, 0f, Z + 1f);
        world.get(foe, Transform.class).teleport(X, 0f, Z + 1f - far);
        world.get(foe, CharacterController.class).yaw = 0f;
        wish.faceX = 0f;
        wish.faceZ = -1f;
        steps(20);
    }
}
