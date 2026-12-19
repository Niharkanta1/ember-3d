package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Noise;
import org.junit.jupiter.api.Test;

/** Explosions (F3-088): falloff, cover, the upward share, damage, events and effects, the limit per step, misuse. */
class ExplosionsTest {

    private static Explosion blast(float x, float y, float z) {
        Explosion e = new Explosion();
        e.centre.set(x, y, z);
        e.radius = 5f;
        e.push = 400f;
        e.upward = 0f;
        e.damage = 60f;
        e.effect = "fx.blast";
        e.sound = "sfx.blast";
        e.shake = 0.5f;
        return e;
    }

    @Test
    void theHalfwayBodyGetsHalfThePushAndOneBehindAWallItsCoverShare() {
        try (Props p = new Props()) {
            p.box("box", 40f, "");
            int near = p.spawn("box", 1f, 0.4f, 0f);     // falloff 0.8
            int far = p.spawn("box", 0f, 0.4f, 2.5f);    // half the radius: 0.5
            int hidden = p.spawn("box", -2.5f, 0.4f, 0f);  // 0.5, behind a wall
            p.wall(-1.2f, 0f);
            p.step();
            p.explosions.explode(blast(0f, 0.4f, 0f));
            p.step();
            Vector3 v = new Vector3();
            assertThat(p.physics.getVelocity(near, v).x).as("400 Ns x 0.8 / 40 kg").isCloseTo(8f, within(0.15f));
            assertThat(p.physics.getVelocity(far, v).z).as("half the push").isCloseTo(5f, within(0.15f));
            assertThat(p.physics.getVelocity(hidden, v).x).as("a quarter of half").isCloseTo(-1.25f, within(0.1f));
        }
    }

    @Test
    void quadraticFalloffAndTheUpwardShare() {
        Explosion e = blast(0f, 0f, 0f);
        e.falloff = Explosion.Falloff.QUADRATIC;
        assertThat(e.falloff(2.5f)).isEqualTo(0.25f);
        assertThat(e.falloff(5f)).isZero();
        e.falloff = Explosion.Falloff.LINEAR;
        assertThat(e.falloff(2.5f)).isEqualTo(0.5f);
        try (Props p = new Props()) {
            p.box("box", 40f, "");
            int box = p.spawn("box", 2f, 0.4f, 0f);
            p.step();
            Explosion up = blast(0f, 0.4f, 0f);
            up.upward = 0.5f;
            p.explosions.explode(up);
            p.step();
            Vector3 v = p.physics.getVelocity(box, new Vector3());
            assertThat(v.y).as("half turned up: 45 degrees").isCloseTo(v.x, within(0.15f));
            assertThat(v.len()).as("the same push in all").isCloseTo(400f * 0.6f / 40f, within(0.15f));
        }
    }

    @Test
    void charactersAreDamagedAndThrownOffTheGroundAndEventsAndEffectsGoOut() {
        try (Props p = new Props()) {
            int hero = p.hero(2f, 0f);
            p.world.add(hero, new Health()).max = 100;
            p.world.get(hero, Health.class).current = 100;
            p.seconds(0.2f);
            int owner = p.world.create();
            Explosion e = blast(0f, 0.4f, 0f);
            e.upward = 0.4f;
            e.owner = owner;
            p.explosions.explode(e);
            p.step();
            float distance = new Vector3(2f, p.pos(hero).y + 1.7f * 0.5f, 0f).dst(0f, 0.4f, 0f);
            Damaged d = p.sent(Damaged.class).get(0);
            assertThat(d.target()).isEqualTo(hero);
            assertThat(d.source()).isEqualTo(owner);
            assertThat(d.amount()).isEqualTo(Math.round(60f * (1f - distance / 5f)));
            assertThat(d.knockbackX()).as("away from the centre").isPositive();
            assertThat(p.world.get(hero, CharacterController.class).velocity.y).as("off the ground").isPositive();
            float x = p.pos(hero).x;
            float highest = 0f;
            for (int i = 0; i < 30; i++) {
                p.step();
                highest = Math.max(highest, p.pos(hero).y);
            }
            assertThat(highest).as("thrown up").isGreaterThan(0.05f);
            assertThat(p.pos(hero).x).as("and away").isGreaterThan(x + 0.3f);

            Exploded boom = p.sent(Exploded.class).get(0);
            assertThat(boom.owner()).isEqualTo(owner);
            assertThat(boom.bodiesPushed()).isEqualTo(1);
            Noise noise = p.sent(Noise.class).get(0);
            assertThat(noise.loudness()).isEqualTo(20f);
            assertThat(noise.source()).isEqualTo(owner);
            assertThat(p.shown).containsExactly("burst fx.blast", "sound sfx.blast", "shake 0.5");
        }
    }

    @Test
    void theHeroBehindAWallTakesOnlyTheCoverShare() {
        try (Props p = new Props()) {
            int open = p.hero(0f, 2f);
            int hidden = p.hero(-2f, 0f);
            for (int hero : new int[] {open, hidden}) {
                p.world.add(hero, new Health()).max = 100;
                p.world.get(hero, Health.class).current = 100;
            }
            p.wall(-1f, 0f);
            p.seconds(0.2f);
            p.explosions.explode(blast(0f, 0.4f, 0f));
            p.step();
            int openTaken = 100 - p.world.get(open, Health.class).current;
            int hiddenTaken = 100 - p.world.get(hidden, Health.class).current;
            assertThat(openTaken).isGreaterThan(20);
            assertThat(hiddenTaken).as("the same distance, a quarter").isCloseTo(Math.round(openTaken * 0.25f),
                    within(1));
        }
    }

    @Test
    void explosionsBreakCratesWithTheirPush() {
        try (Props p = new Props()) {
            p.crate("crate", 3, "", "");
            int crate = p.spawn("crate", 1.5f, 0.4f, 0f);
            p.step();
            p.explosions.explode(blast(0f, 0.4f, 0f));
            p.step();
            p.step();
            assertThat(p.world.isAlive(crate)).isFalse();
            assertThat(p.sent(PropBroken.class)).hasSize(1);
            Vector3 v = new Vector3();
            float mean = 0f;
            for (int piece : p.pieces()) {
                mean += p.physics.getVelocity(piece, v).x;
            }
            assertThat(mean / p.pieces().size()).as("the pieces fly away from the blast").isGreaterThan(3f);
        }
    }

    @Test
    void noMoreThanMaxPerFrameAreResolvedInAStep() {
        try (Props p = new Props()) {
            p.step();
            Explosion e = blast(0f, 0.4f, 0f);
            for (int i = 0; i < 10; i++) {
                e.centre.x = i * 20f;
                p.explosions.explode(e);   // copied: the request is reused
            }
            assertThat(p.explosions.waiting()).isEqualTo(10);
            int[] resolved = new int[4];
            for (int i = 0; i < resolved.length; i++) {
                p.step();
                resolved[i] = p.explosions.resolvedLastStep();
            }
            assertThat(resolved).containsExactly(4, 4, 2, 0);
            assertThat(p.sent(Exploded.class)).extracting(Exploded::x)
                    .containsExactly(0f, 20f, 40f, 60f, 80f, 100f, 120f, 140f, 160f, 180f);
        }
    }

    @Test
    void misuseIsNamed() {
        try (Props p = new Props()) {
            Explosion e = blast(0f, 0f, 0f);
            e.radius = 0f;
            assertThatThrownBy(() -> p.explosions.explode(e)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("radius");
            p.box("barrel", 30f, ", \"Explosive\": { \"explosion\": \"explosion.nothing\" }");
            int barrel = p.spawn("barrel", 0f, 0.4f, 0f);
            p.world.setName(barrel, "barrel-7");
            assertThatThrownBy(p::step).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("barrel-7").hasMessageContaining("explosion.nothing");
        }
        assertThatThrownBy(() -> Explosion.parse(new JsonReader().parse("{ \"radius\": 4, \"blast\": 2 }"),
                "explosions/x.explosion.json")).hasMessageContaining("explosions/x.explosion.json")
                .hasMessageContaining("blast");
        assertThatThrownBy(() -> Explosion.parse(new JsonReader().parse("{ \"radius\": -1 }"), "x"))
                .hasMessageContaining("radius");
    }

    @Test
    void namedValuesComeFromTheAssets() {
        try (Props p = new Props()) {
            p.assets.put("explosion.barrel", "{ \"radius\": 5, \"push\": 450, \"upward\": 0.35, \"damage\": 70,"
                    + " \"falloff\": \"quadratic\", \"effect\": \"fx.barrel-blast\", \"sound\": \"sfx.barrel-blast\","
                    + " \"shake\": 0.5 }");
            assertThat(p.explosions.defineAll(p.assets)).isEqualTo(1);
            Explosion e = p.explosions.defined("explosion.barrel");
            assertThat(e.push).isEqualTo(450f);
            assertThat(e.upward).isEqualTo(0.35f);
            assertThat(e.falloff).isEqualTo(Explosion.Falloff.QUADRATIC);
            assertThat(e.effect).isEqualTo("fx.barrel-blast");
            assertThat(e.coverShare).as("a default").isEqualTo(0.25f);
            assertThat(e.owner).isEqualTo(World.NONE);
        }
    }
}
