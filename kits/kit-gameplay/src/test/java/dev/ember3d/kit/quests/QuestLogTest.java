package dev.ember3d.kit.quests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.ZoneEntered;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Quests as they are played (F3-134, criteria 1 to 4). */
class QuestLogTest {

    /** The quest of the spec, one of places, and one that waits for the game. */
    static final String BOOK = """
            { "version": 1, "quests": [
              { "id": "lantern", "title": "quest.lantern", "rewards": { "coins": 30 }, "stages": [
                { "id": "find", "text": "quest.lantern.find", "objectives": [
                  { "id": "lantern", "have": "item:lantern", "need": 1, "place": "crypt-door" },
                  { "id": "rats", "count": "rat", "need": 5, "optional": true } ] },
                { "id": "return", "text": "quest.lantern.return", "choice": ["keep"], "objectives": [
                  { "id": "told", "flag": "miller.has-lantern", "is": true } ] },
                { "id": "keep", "text": "quest.lantern.keep", "end": "failed" } ] },
              { "id": "walk", "title": "A walk", "stages": [
                { "id": "mill", "objectives": [ { "id": "there", "count": "zone:mill" } ] },
                { "id": "home", "objectives": [ { "id": "back", "count": "zone:home" },
                                                { "id": "day", "flag": "day", "is": 3 } ] } ] },
              { "id": "herbs", "title": "Herbs", "stages": [
                { "id": "ask" },
                { "id": "pick", "objectives": [ { "id": "herbs", "have": "item:herb", "need": 3 } ] },
                { "id": "bring", "objectives": [ { "id": "given", "flag": "herbs.given" } ] } ] } ] }
            """;

    /** The game that runs; one that is loaded has a new one. */
    World world;
    final DefaultEventBus events = new DefaultEventBus(false);
    final WorldFlags flags = new WorldFlags(events);
    final Map<String, Integer> bag = new HashMap<>();
    final List<String> told = new ArrayList<>();
    QuestLog log = log(BOOK);

    QuestLogTest() {
        events.on(QuestStarted.class, e -> told.add("start " + e.quest()));
        events.on(ObjectiveChanged.class, e -> told.add(e.objective() + " " + e.have() + "/" + e.need()));
        events.on(StageReached.class, e -> told.add("stage " + e.stage()));
        events.on(QuestFinished.class, e -> told.add((e.failed() ? "failed " : "done ") + e.quest()));
    }

    private QuestLog log(String book) {
        world = new World(false);
        QuestLog out = new QuestLog(world, QuestBook.parse(new JsonReader().parse(book), "test"), flags, events)
                .source("item", name -> bag.getOrDefault(name, 0));
        world.addSystem(out);
        return out;
    }

    private void step() {
        world.runPhase(Phase.FIXED, new TimeState(1f / 60f));
    }

    @Test
    void aQuestIsPlayedToItsGoodEnd() {
        assertThat(log.state("lantern")).isEqualTo(QuestState.UNKNOWN);
        assertThat(log.start("lantern")).isTrue();
        assertThat(log.start("lantern")).isFalse();
        log.tell("rat", 2);
        log.tell("cat", 2);
        step();
        assertThat(log.followed().text()).isEqualTo("quest.lantern.find");
        assertThat(log.followed().next().place()).isEqualTo("crypt-door");
        bag.put("lantern", 1);
        step();
        step();
        assertThat(log.quest("lantern").stage()).isEqualTo("return");
        flags.set("miller.has-lantern", true);
        step();
        step();
        assertThat(told).containsExactly("start lantern", "rats 2/5", "lantern 1/1", "stage return", "told 1/1",
                "done lantern");
        assertThat(log.state("lantern")).isEqualTo(QuestState.DONE);
        assertThat(log.quest("lantern").rewards()).containsEntry("coins", 30);
        assertThat(log.followed()).isNull();
        assertThat(log.start("lantern")).as("only once").isFalse();
    }

    @Test
    void theOtherEndIsReachedWhenTheGameSaysSo() {
        log.start("lantern");
        assertThat(log.advance("lantern", "keep")).as("not from the first stage").isFalse();
        bag.put("lantern", 1);
        step();
        assertThat(log.advance("lantern", "keep")).isTrue();
        assertThat(told).containsExactly("start lantern", "lantern 1/1", "stage return", "stage keep",
                "failed lantern");
        assertThat(log.advance("lantern", "return")).as("it is over").isFalse();
        assertThat(log.quest("lantern").text()).isEqualTo("quest.lantern.keep");
        log.fail("lantern");
        assertThat(told).hasSize(5);
    }

    @Test
    void whatOneHasCanBeLostAsLongAsTheStageLasts() {
        log.start("herbs");
        step();
        assertThat(log.quest("herbs").stage()).as("without objectives it waits").isEqualTo("ask");
        log.advance("herbs", "pick");
        bag.put("herb", 2);
        step();
        bag.put("herb", 0);
        step();
        assertThat(log.quest("herbs").next().have()).isZero();
        bag.put("herb", 7);
        step();
        bag.put("herb", 0);
        step();
        assertThat(told).containsExactly("start herbs", "stage pick", "herbs 2/3", "herbs 0/3", "herbs 3/3",
                "stage bring");
        assertThat(log.quest("herbs").stage()).isEqualTo("bring");
    }

    @Test
    void onlyWhatIsStillThereCountsFromBefore() {
        log.tell("rat", 5);
        log.start("lantern");
        assertThat(log.quest("lantern").objectives().get(1).have()).as("killed before").isZero();
        bag.put("lantern", 1);
        flags.set("miller.has-lantern", true);
        step();
        assertThat(told).as("a stage that is met at once is passed at once").containsExactly("start lantern",
                "lantern 1/1", "stage return", "told 1/1", "done lantern");
    }

    @Test
    void zonesAreHeard() {
        log.start("walk");
        events.publish(new ZoneEntered(1, 2, "home"));
        events.publish(new ZoneEntered(1, 2, "mill"));
        events.publish(new ZoneEntered(1, 2, "home"));
        flags.set("day", 2);
        step();
        assertThat(log.state("walk")).isEqualTo(QuestState.OPEN);
        flags.set("day", 3);
        step();
        assertThat(told).containsExactly("start walk", "there 1/1", "stage home", "back 1/1", "day 1/1", "done walk");
    }

    @Test
    void theOneFollowedIsChosenOrTheOldest() {
        assertThat(log.followed()).isNull();
        log.start("walk");
        log.start("herbs");
        assertThat(log.followed().id()).isEqualTo("walk");
        log.follow("herbs");
        assertThat(log.followed().id()).isEqualTo("herbs");
        log.finish("herbs");
        assertThat(log.followed().id()).isEqualTo("walk");
        assertThat(log.quests()).extracting(Quest::id).containsExactly("walk", "herbs");
    }

    @Test
    void hearersMayPlayOn() {
        events.on(StageReached.class, e -> {
            if (e.stage().equals("return")) {
                log.advance("lantern", "keep");
            }
        });
        events.on(QuestFinished.class, e -> log.start("walk"));
        events.on(QuestStarted.class, e -> log.tell("zone:mill", 1));
        bag.put("lantern", 1);
        log.start("lantern");
        assertThat(told).containsExactly("start lantern", "lantern 1/1", "stage return", "stage keep",
                "failed lantern", "start walk", "there 1/1", "stage home");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void savedAnywhereItPlaysOnTheSame(int at) {
        List<Runnable> way = List.of(() -> log.start("lantern"), () -> log.tell("rat", 2),
                () -> bag.put("lantern", 1), () -> log.tell("rat", 4), () -> log.start("walk"),
                () -> flags.set("miller.has-lantern", true));
        for (int i = 0; i < way.size(); i++) {
            way.get(i).run();
            step();
            if (i == at) {
                SaveData slot = new SaveData();
                log.save(slot);
                int before = told.size();
                log = log(BOOK);
                log.load(SaveData.parse(slot.toJson()));
                step();
                assertThat(told).as("loading tells nothing").hasSize(before);
            }
        }
        assertThat(told.stream().distinct()).containsExactly("start lantern", "rats 2/5", "lantern 1/1",
                "stage return", "start walk", "told 1/1", "done lantern");
        assertThat(log.state("lantern")).isEqualTo(QuestState.DONE);
        assertThat(log.followed().id()).isEqualTo("walk");
    }

    @Test
    void aSaveOfAnOlderGameIsTakenAsFarAsItGoes() {
        bag.put("lantern", 1);
        log.start("lantern");
        log.start("herbs");
        SaveData slot = new SaveData();
        log.save(slot);
        bag.clear();
        QuestLog newer = log("""
                { "version": 1, "quests": [ { "id": "lantern", "title": "x", "stages": [
                    { "id": "begin", "objectives": [ { "id": "a", "count": "a" } ] },
                    { "id": "find", "objectives": [ { "id": "b", "count": "b" } ] } ] } ] }
                """);
        newer.load(slot);
        assertThat(newer.quest("lantern").stage()).as("\"return\" is gone, \"find\" was before it").isEqualTo("find");
        assertThat(newer.quests()).as("herbs are gone").hasSize(1);
        newer.tell("b", 1);
        assertThat(newer.state("lantern")).isEqualTo(QuestState.DONE);
        newer.load(new SaveData());
        assertThat(newer.quests()).isEmpty();
    }

    @Test
    void mistakesInTheGameAreNamed() {
        assertThatThrownBy(() -> log.start("lantren")).hasMessageContaining("[lantern, walk, herbs]");
        assertThatThrownBy(() -> log.advance("lantern", "x")).hasMessageContaining("[find, return, keep]");
        QuestLog bare = new QuestLog(world, QuestBook.parse(new JsonReader().parse(BOOK), "test"), flags, events);
        assertThatThrownBy(() -> bare.start("lantern")).hasMessageContaining("asks \"item\"");
        assertThat(bare.quests()).isEmpty();
    }
}
