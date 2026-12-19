package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.RigidBody;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Props that take damage, strike things and break into pieces (F3-087, criteria 1 to 3). */
class PropBreakSystemTest {

    @Test
    void aCrateMovesWithEachShotAndBreaksAtNoHealthIntoPiecesThatFlyWithTheLastPush() {
        try (Props p = new Props()) {
            p.crate("crate", 3, "", "");
            int crate = p.spawn("crate", 0f, 0.4f, 0f);
            p.seconds(0.5f);
            float x = p.pos(crate).x;
            for (int shot = 0; shot < 2; shot++) {
                p.physics.addImpulse(crate, 40f * 2f, 0f, 0f);   // the shot's push, as PhysicsShots gives it
                p.health.damage(crate, 1, World.NONE, 4f, 0f, 0f);
                p.seconds(0.3f);
                assertThat(p.pos(crate).x).as("moved by shot " + shot).isGreaterThan(x + 0.2f);
                x = p.pos(crate).x;
            }
            assertThat(p.pieces()).isEmpty();

            p.health.damage(crate, 1, World.NONE, 6f, 0f, 0f);
            p.step();
            assertThat(p.world.isAlive(crate)).isFalse();
            List<Integer> pieces = p.pieces();
            assertThat(pieces).hasSize(3);
            assertThat(p.sent(PropBroken.class)).singleElement()
                    .satisfies(b -> assertThat(b.pieces()).isEqualTo(3));
            Vector3 v = new Vector3();
            for (int piece : pieces) {
                assertThat(p.physics.getVelocity(piece, v).x).as("pushed along +X").isGreaterThan(3f);
                assertThat(p.world.get(piece, RigidBody.class).layer).isEqualTo(PieceSettings.DEBRIS);
                assertThat(p.pos(piece).dst(x, 0.4f, 0f)).as("near the crate").isLessThan(1.2f);
            }
        }
    }

    @Test
    void aBarrelFallingSixMetresBreaksOnLandingAndOneSetDownGentlyDoesNot() {
        try (Props p = new Props()) {
            p.crate("barrel", 0, ", \"breakSpeed\": 9", ", \"hitSpeed\": 9");
            int dropped = p.spawn("barrel", 0f, 6.4f, 0f);
            int gentle = p.spawn("barrel", 4f, 0.45f, 0f);
            p.seconds(2f);
            assertThat(p.world.isAlive(dropped)).as("fell 6 m").isFalse();
            assertThat(p.world.isAlive(gentle)).as("set down").isTrue();
            assertThat(p.pieces()).hasSize(3);
        }
    }

    @Test
    void aStrikeOverTheBreakSpeedCostsHealthByTheSpeedOverIt() {
        try (Props p = new Props()) {
            p.crate("crate", 100, ", \"breakSpeed\": 5, \"impactDamage\": 4", ", \"hitSpeed\": 5");
            int crate = p.spawn("crate", 0f, 6.4f, 0f);   // lands at about 10.8 m/s
            p.seconds(2f);
            int left = p.world.get(crate, dev.ember3d.kit.common.Health.class).current;
            assertThat(left).as("lost about 4 x 5.8").isBetween(100 - 30, 100 - 18);
            assertThat(p.pieces()).isEmpty();
        }
    }

    @Test
    void piecesStopNeitherThePlayersCapsuleNorShots() {
        try (Props p = new Props()) {
            p.crate("crate", 1, "", "");
            int crate = p.spawn("crate", 0f, 0.4f, 2f);
            int hero = p.hero(0f, 0f);
            p.seconds(0.3f);
            p.breaks.breakProp(crate);
            p.step();
            assertThat(p.pieces()).hasSize(3);
            p.seconds(0.6f);   // pieces settle on the floor around z = 2

            CastHit hit = new CastHit();
            int shotMask = PieceSettings.withoutDebris(~0);
            for (int piece : p.pieces()) {
                Vector3 at = p.pos(piece);
                boolean found = p.physics.raycast(new Vector3(at.x, at.y + 2f, at.z), new Vector3(0f, -1f, 0f),
                        2f, shotMask, World.NONE, hit);
                assertThat(found && hit.entity == piece).as("a shot passes piece " + piece).isFalse();
            }
            p.world.get(hero, dev.ember3d.kit.character.CharacterController.class).moveZ = 1f;
            p.seconds(1.2f);
            assertThat(p.pos(hero).z).as("walked through the debris").isGreaterThan(4f);
        }
    }

    @Test
    void aPiecePrefabWithoutADynamicBodyIsAnErrorNamingThePropAndPiece() {
        try (Props p = new Props()) {
            p.assets.put("rock", "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": {} } }");
            p.assets.put("bad", "{ \"version\": 1, \"components\": { \"Transform\": {}, \"RigidBody\": { \"type\":"
                    + " \"DYNAMIC\" }, \"Breakable\": { \"pieces\": [\"rock\"] } } }");
            p.world.setName(p.spawn("bad", 0f, 1f, 0f), "bad");
            assertThatThrownBy(p::step).hasMessageContaining("bad: ").hasMessageContaining("piece 'rock' needs a "
                    + "dynamic RigidBody");
        }
    }

    @Test
    void theStringListOfPiecesReadsFromThePrefab() {
        try (Props p = new Props()) {
            p.crate("crate", 1, "", "");
            int crate = p.spawn("crate", 0f, 0.4f, 0f);
            Breakable b = p.world.get(crate, Breakable.class);
            assertThat(b.pieces).containsExactly("plank", "plank", "chip");
            assertThat(b.pieceOffsets).hasSize(9);
        }
    }
}
