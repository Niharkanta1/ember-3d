package dev.ember3d.kit.dialogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.NavBackend;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.WalkerSystem;
import dev.ember3d.kit.ai.Way;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Conversations (F3-132): who talks, who stands still, what is remembered, and that nobody is ever caught in one. */
class TalksTest {

    private static final float DT = 1f / 60f;
    private static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": { "actions": { "interact": ["E"] } },
                "menu": { "actions": { "menu_ok": ["M"] } },
                "ui": { "actions": { "ui_confirm": ["ENTER"] } } } }
            """;

    @BeforeAll
    static void loadNatives() {
        GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final DefaultInput input = new DefaultInput(time, events);
    final WorldFlags flags = new WorldFlags(events);
    final Stories stories = new Stories().put("ink.test", "test.ink.json").put("ink.town", "town.ink.json");
    final Set<String> bag = new TreeSet<>();
    final List<String> told = new ArrayList<>();
    final Talks talks;
    final GameLoop loop;
    final int player;
    final int elder;

    TalksTest() {
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "test.json"));
        talks = talks();
        world.addSystem(talks);
        loop = new GameLoop(() -> 16_666_668L, time, phase -> world.runPhase(phase, time), 5);
        player = person(0f, 0f, null, "");
        elder = person(2f, 0f, "elder", "Grik");
        events.on(TalkStarted.class, e -> told.add("start"));
        events.on(TalkLine.class, e -> told.add((e.speaking() == elder ? "elder" : e.speaking() == player ? "player"
                : "none") + ": " + e.text()));
        events.on(TalkEnded.class, e -> told.add("end"));
    }

    private Talks talks() {
        Talks out = new Talks(world, stories.assets, events, null, input, flags);
        out.bind("has", args -> bag.contains((String) args[0]));
        out.bind("give", args -> bag.add((String) args[0]));
        out.bind("take", args -> bag.remove((String) args[0]));
        out.bind("set_flag", args -> {
            flags.set((String) args[0], true);
            return null;
        });
        return out;
    }

    private int person(float x, float z, String knot, String name) {
        int entity = world.create();
        world.add(entity, new Transform()).position.set(x, 0f, z);
        world.add(entity, new Intent());
        if (knot != null) {
            Talker talker = world.add(entity, new Talker());
            talker.story = "ink.town";
            talker.knot = knot;
            talker.name = name;
        }
        return entity;
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) {
            loop.frame();
        }
    }

    @Test
    void aConversationIsToldAndChangesTheGame() {
        assertThat(talks.start(player, elder)).isTrue();
        assertThat(talks.start(player, elder)).as("one at a time").isFalse();
        assertThat(input.topContext()).isEqualTo("ui");
        Talk talk = talks.current();
        assertThat(talk.speaker()).isEqualTo("Grik");
        assertThat(talk.speaking()).isEqualTo(elder);
        talk.next();
        assertThat(talk.text()).startsWith("My cellar is full");
        assertThat(talk.choices()).containsExactly("I'll take a look.", "Not today.");
        talk.next();
        assertThat(talk.choices()).as("a choice cannot be passed").hasSize(2);
        assertThatThrownBy(() -> talk.choose(2)).isInstanceOf(IndexOutOfBoundsException.class);
        talk.choose(0);
        assertThat(bag).isEmpty();
        talk.next();
        assertThat(bag).containsExactly("key.cellar");
        talk.next();
        assertThat(talks.current()).isNull();
        assertThat(input.topContext()).isEqualTo("gameplay");
        assertThat(told).containsExactly("start", "elder: Ah, a knight! Just in time.",
                "elder: My cellar is full of strange noises, and my tonic is down there.",
                "elder: Bless you. Here is the key.", "none: You received the cellar key.", "end");
        assertThat(world.has(player, Busy.class) || world.has(elder, Busy.class)).isFalse();
        talk.next();
        talk.end();
        assertThat(told).as("an old talk does nothing").endsWith("none: You received the cellar key.", "end");
    }

    @Test
    void onlyATalkerWithAStoryTalks() {
        int stone = person(1f, 1f, null, "");
        assertThat(talks.start(player, stone)).isFalse();
        world.get(elder, Talker.class).story = "";
        assertThat(talks.start(player, elder)).isFalse();
        world.get(elder, Talker.class).story = "ink.none";
        assertThatThrownBy(() -> talks.start(player, elder)).hasMessageContaining("ink.none");
        world.get(elder, Talker.class).story = "ink.town";
        world.get(elder, Talker.class).knot = "elderr";
        assertThatThrownBy(() -> talks.start(player, elder)).hasMessageContaining("\"elderr\"")
                .hasMessageContaining("[cellar_door, chest, chest_empty, elder, elder.ask, slime]");
        assertThat(world.has(player, Busy.class)).isFalse();
        assertThat(input.topContext()).isEqualTo("gameplay");
        assertThat(told).isEmpty();
    }

    @Test
    void bothStandAndLookAtEachOther() {
        world.get(player, Intent.class).moveX = 1f;
        world.get(elder, Intent.class).firing = true;
        int board = person(0f, 3f, "elder", "");
        world.remove(board, Intent.class);
        talks.start(player, elder);
        steps(1);
        assertThat(world.get(player, Intent.class).moveX).isZero();
        assertThat(world.get(elder, Intent.class).firing).isFalse();
        assertThat(world.get(player, Intent.class).faceX).isCloseTo(1f, within(1e-3f));
        assertThat(world.get(elder, Intent.class).faceX).isCloseTo(-1f, within(1e-3f));
        talks.current().end();
        assertThat(world.get(player, Intent.class).faceX).isZero();

        talks.start(player, board);   // without an Intent it turns by itself: half round in half a second
        steps(15);
        Vector3 forward = world.get(board, Transform.class).getForward(new Vector3());
        assertThat(Math.abs(forward.x)).as("on its way").isGreaterThan(0.5f);
        steps(30);
        assertThat(world.get(board, Transform.class).getForward(forward).z).isCloseTo(-1f, within(1e-3f));
        talks.current().end();
        world.get(board, Transform.class).setRotation(0f, 0f, 0f);
        world.get(board, Talker.class).turns = false;
        talks.start(player, board);
        steps(30);
        assertThat(world.get(board, Transform.class).getForward(forward).z).isCloseTo(1f, within(1e-3f));
    }

    @Test
    void aPatrolRestsAndGoesOnFromWhereItWas() {
        world.add(elder, new Brain()).state = "round";
        world.add(elder, new Walker());
        world.addSystem(new BrainSystem(world).state("round",
                Brains.patrol(1f, null, new Vector3(2f, 0f, 20f), new Vector3(2f, 0f, -20f))));
        world.addSystem(new WalkerSystem(world, new Straight(), events));
        steps(30);
        assertThat(world.get(elder, Intent.class).moveZ).isGreaterThan(0.5f);
        float before = world.get(elder, Brain.class).stateTime;

        talks.start(player, elder);
        steps(60);
        assertThat(world.get(elder, Intent.class).moveZ).isZero();
        assertThat(world.get(elder, Intent.class).faceX).isCloseTo(-1f, within(1e-3f));
        assertThat(world.get(elder, Brain.class).stateTime).isEqualTo(before);

        talks.current().end();
        steps(10);
        assertThat(world.get(elder, Intent.class).moveZ).isGreaterThan(0.5f);
        assertThat(world.get(elder, Walker.class).target.z).isEqualTo(20f);
    }

    /** Everything is walked straight. */
    private static final class Straight implements NavBackend {
        @Override
        public boolean findWay(Vector3 from, Vector3 to, int kind, Way out) {
            out.clear();
            out.add(from.x, from.y, from.z, WayKind.WALK, 0);
            out.add(to.x, to.y, to.z, WayKind.WALK, 0);
            return true;
        }

        @Override
        public boolean walkableStraight(Vector3 from, Vector3 to, int kind) {
            return true;
        }

        @Override
        public boolean nearestWalkable(Vector3 point, int kind, Vector3 out) {
            out.set(point);
            return true;
        }

        @Override
        public boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out) {
            out.set(around);
            return true;
        }
    }

    @Test
    void theStoryRemembersAcrossSaves() {
        talks.start(player, elder);
        Talk talk = talks.current();
        talk.next();
        talk.choose(1);
        SaveData slot = new SaveData();
        talks.save(slot);
        slot = SaveData.parse(slot.toJson());

        talks.load(slot);
        assertThat(talks.current()).as("loading ends what is being said").isNull();
        SaveData again = new SaveData();
        talks.save(again);
        assertThat(again.keys()).as("a story nobody has told since is kept").containsExactly("ink.town");
        talks.start(player, elder);
        assertThat(talks.current().text()).isEqualTo("Back again? Changed your mind?");
        talks.load(new SaveData());
        talks.start(player, elder);
        assertThat(talks.current().text()).isEqualTo("Ah, a knight! Just in time.");
    }

    @Test
    void aStateThatNoLongerFitsBeginsTheStoryAnew() {
        talks.load(new SaveData().set("ink.town", "{ \"old\": 1 }"));
        assertThat(talks.start(player, elder)).isTrue();
        assertThat(talks.current().text()).isEqualTo("Ah, a knight! Just in time.");
    }

    @Test
    void aChangedStoryIsToldTheNextTimeAndKeepsWhatWasSaid() {
        talks.start(player, elder);
        String was = stories.json.get("ink.town").toString();
        stories.json.put("ink.town", new JsonReader().parse(was.replace("Back again?", "You again?")));
        events.publish(new AssetReloaded("ink.town", "json", "town.ink.json"));
        Talk talk = talks.current();
        talk.next();
        assertThat(talk.choices()).as("this one goes on").hasSize(2);
        talk.choose(1);
        talk.end();
        talks.start(player, elder);
        assertThat(talks.current().text()).isEqualTo("You again? Changed your mind?");
    }

    @Test
    void nobodyIsCaughtInAConversation() {
        talks.start(player, elder);
        world.destroy(elder);
        steps(2);
        assertThat(talks.current()).isNull();
        assertThat(world.has(player, Busy.class)).isFalse();
        assertThat(input.topContext()).isEqualTo("gameplay");
        assertThat(told).endsWith("end");

        int other = person(1f, 0f, "elder", "Grik");
        talks.bind("has", args -> {
            throw new IllegalStateException("the bag is lost");
        });
        assertThat(talks.start(player, other)).as("the story fails at its first line").isTrue();
        assertThat(talks.current()).isNull();
        assertThat(world.has(player, Busy.class) || world.has(other, Busy.class)).isFalse();

        talks.bind("has", args -> false);
        talks.start(player, other);
        input.pushContext("menu");   // a pause menu above it
        talks.current().end();
        assertThat(input.topContext()).isEqualTo("menu");
        input.popContext();
        steps(1);
        assertThat(input.topContext()).isEqualTo("gameplay");

        talks.start(player, other);
        world.clear();   // the scene ends
        assertThat(talks.current()).isNull();
        assertThat(input.topContext()).isEqualTo("gameplay");
    }

    @Test
    void whoIsBusyOtherwiseStaysSo() {
        world.add(elder, new Busy());
        talks.start(player, elder);
        talks.current().end();
        assertThat(world.has(elder, Busy.class)).isTrue();
        assertThat(world.has(player, Busy.class)).isFalse();
    }

    @Test
    void flagsAreThereForEveryStory() {
        flags.set("quest.done", true);
        talks.start(player, elder);
        assertThat(talks.current().text()).startsWith("The cellar is quiet again");
        talks.current().end();
        talks.bind("flag", args -> false);
        talks.start(player, elder);
        assertThat(talks.current().text()).as("the game's own").startsWith("Ah, a knight!");
    }

    @Test
    void aTalkerWithoutAKnotTellsTheStoryOnce() {
        Talker talker = world.get(elder, Talker.class);
        talker.story = "ink.test";
        talker.knot = "";
        talker.name = "guard";
        talks.start(player, elder);
        Talk talk = talks.current();
        assertThat(talk.speaking()).as("by the tag").isEqualTo(elder);
        assertThat(talk.tag("mood")).isEqualTo("stern");
        assertThat(talk.canLeave()).isFalse();
        talk.choose(1);
        talk.next();
        assertThat(talk.speaker()).isEmpty();
        talk.next();
        assertThat(talks.current()).isNull();
        assertThat(talks.start(player, elder)).as("nothing left to say").isFalse();
        assertThat(input.topContext()).isEqualTo("gameplay");
    }
}
