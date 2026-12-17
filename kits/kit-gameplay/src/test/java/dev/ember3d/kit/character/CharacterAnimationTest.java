package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What a character tells its state machine (F3-069, criterion 6). */
class CharacterAnimationTest {

    private static final List<String> FLOATS = List.of("speed", "rise", "climbProgress");
    private static final List<String> BOOLS = List.of("grounded", "slide", "hang", "climb");
    private static final List<String> TRIGGERS = List.of("jump", "airJump", "wallJump", "land");

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final int hero = world.create();
    private final CharacterController c = world.add(hero, new CharacterController());
    private final CharacterAnimation animation = world.add(hero, new CharacterAnimation());
    private final AnimationStates states = world.add(hero, new AnimationStates("asm.hero"));

    /** Each trigger has a state of its own, from which it goes back at once. */
    private void start(String floats, List<String> bools, List<String> triggers) {
        StringBuilder parameters = new StringBuilder(floats);
        StringBuilder rest = new StringBuilder();
        StringBuilder transitions = new StringBuilder();
        for (String b : bools) {
            parameters.append(parameters.isEmpty() ? "" : ", ").append('"').append(b).append("\": \"bool\"");
        }
        for (String t : triggers) {
            parameters.append(parameters.isEmpty() ? "" : ", ").append('"').append(t).append("\": \"trigger\"");
            rest.append(", \"").append(t).append("\": { \"clip\": \"B\" }");
            transitions.append(transitions.isEmpty() ? "" : ", ").append("{ \"from\": \"idle\", \"to\": \"").append(t)
                    .append("\", \"when\": \"").append(t).append("\" }, { \"from\": \"").append(t)
                    .append("\", \"to\": \"idle\", \"after\": 0.0001 }");
        }
        JsonValue file = new JsonReader().parse("{ \"version\": 1, \"initial\": \"idle\", \"parameters\": { " + parameters
                + " }, \"states\": { \"idle\": { \"clip\": \"A\" }" + rest + " }, \"transitions\": [ " + transitions
                + " ] }");
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "contains", "isLoaded" -> true;
                    case "type" -> "asm";
                    case "path" -> "hero.asm.json";
                    case "generation" -> 0;
                    default -> file;
                });
        world.addSystem(new CharacterAnimationSystem(world, events));
        world.addSystem(new AnimationStatesSystem(world, assets, events));
        update();
    }

    private void update() {
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    @Test
    void itSetsWhatTheFileDeclares() {
        start("\"speed\": \"float\", \"rise\": \"float\", \"climbProgress\": \"float\"", BOOLS, List.of());
        WallMoves walls = world.add(hero, new WallMoves());
        LedgeGrab ledge = world.add(hero, new LedgeGrab());
        c.velocity.set(3f, -2f, 4f);
        c.platformVelocity.set(50f, 0f, 0f);
        c.grounded = true;
        walls.sliding = true;
        update();
        assertThat(states.get("speed")).isCloseTo(5f, within(1e-5f));
        assertThat(states.get("rise")).isEqualTo(-2f);
        assertThat(states.get("grounded")).isEqualTo(1f);
        assertThat(states.get("slide")).isEqualTo(1f);
        assertThat(states.get("hang")).isZero();
        walls.sliding = false;
        c.grounded = false;
        ledge.climbing = true;
        ledge.progress = 0.4f;
        update();
        assertThat(states.get("slide")).isZero();
        assertThat(states.get("grounded")).isZero();
        assertThat(states.get("climb")).isEqualTo(1f);
        assertThat(states.get("climbProgress")).isEqualTo(0.4f);
        ledge.climbing = false;
        ledge.hanging = true;
        update();
        assertThat(states.get("hang")).isEqualTo(1f);
        assertThat(states.get("climbProgress")).isZero();
    }

    @Test
    void aCharacterWithoutAbilitiesAndAFileWithFewParametersAreFine() {
        start("\"speed\": \"float\"", List.of("hang"), List.of());
        c.velocity.set(1f, 0f, 0f);
        events.queue(new Jumped(hero, Jumped.Kind.GROUND));
        events.queue(new Landed(hero, 9f));
        update();
        assertThat(states.get("speed")).isEqualTo(1f);
        assertThat(states.get("hang")).isZero();
        assertThat(FLOATS.stream().filter(states::has)).containsExactly("speed");
        assertThat(BOOLS.stream().filter(states::has)).containsExactly("hang");
    }

    @Test
    void jumpsAndHardLandingsAreTriggers() {
        start("", List.of(), TRIGGERS);
        expect(Jumped.Kind.GROUND, "jump");
        expect(Jumped.Kind.COYOTE, "jump");
        expect(Jumped.Kind.AIR, "airJump");
        expect(Jumped.Kind.WALL, "wallJump");
        expect(Jumped.Kind.LEDGE, "jump");
        events.queue(new Landed(hero, 3.9f));
        update();
        assertThat(states.state()).isEqualTo("idle");
        events.queue(new Landed(hero, 4f));
        events.queue(new Landed(hero, 5f));   // two steps in one frame
        update();
        assertThat(states.state()).isEqualTo("land");
        states.go("idle", 0f);
        animation.landSpeed = 10f;
        update();
        events.queue(new Landed(hero, 8f));
        update();
        assertThat(states.state()).isEqualTo("idle");
    }

    private void expect(Jumped.Kind kind, String state) {
        events.queue(new Jumped(hero, kind));
        update();
        assertThat(states.state()).isEqualTo(state);
        states.go("idle", 0f);
        update();
        assertThat(states.state()).isEqualTo("idle");
    }
}
