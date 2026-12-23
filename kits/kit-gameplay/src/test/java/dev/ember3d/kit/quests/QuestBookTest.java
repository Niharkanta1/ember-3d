package dev.ember3d.kit.quests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;

/** What is wrong in a quest file is named with quest and stage (F3-134, criterion 6). */
class QuestBookTest {

    private static QuestBook book(String text) {
        return QuestBook.parse(new JsonReader().parse(text), "village");
    }

    @Test
    void aRightOneHasNoProblems() {
        assertThat(book(QuestLogTest.BOOK).ids()).containsExactly("lantern", "walk", "herbs");
        assertThat(book(QuestLogTest.BOOK).problems(id -> true, place -> true)).isEmpty();
    }

    @Test
    void allMistakesAreToldAtOnce() {
        assertThatThrownBy(() -> book("""
                { "version": 1, "quests": [
                  { "id": "a", "stages": [
                    { "id": "one", "choice": ["tow"], "objectives": [
                      { "id": "x", "count": "rat", "flag": "f" }, { "id": "y", "have": "lantern" },
                      { "id": "z", "count": "rat", "need": 0 } ] },
                    { "id": "one", "end": "over" } ] },
                  { "id": "b" } ] }
                """)).hasMessage("""
                village: quest "a", stage "one", objective "x" needs one of count, have and flag
                village: quest "a", stage "one", objective "y": have must be <source>:<name>, such as item:lantern \
                (was "lantern")
                village: quest "a", stage "one", objective "z": need must be 1 or more
                village: quest "a", stage 2: the id "one" is taken
                village: quest "a", stage "one": end must be done or failed (was "over")
                village: quest "a", stage "one": choice names the stage "tow", which does not exist
                village: quest "b" needs stages""");
        assertThatThrownBy(() -> book("{}")).hasMessageContaining("expected");
    }

    @Test
    void whatCanBePlayedButIsWrongIsTold() {
        QuestBook book = book("""
                { "version": 1, "quests": [ { "id": "a", "title": "quest.a", "stages": [
                    { "id": "one", "text": "quest.none", "objectives": [
                      { "id": "x", "count": "rat", "place": "crpyt" } ] },
                    { "id": "two", "text": "A plain text. With words.", "end": "done" },
                    { "id": "three" } ] } ] }
                """);
        assertThat(book.problems(id -> id.equals("quest.a"), place -> place.equals("crypt"))).containsExactly(
                "village: quest \"a\", stage \"one\": there is no text \"quest.none\"",
                "village: quest \"a\", stage \"one\", objective \"x\": no map has a spawn point \"crpyt\"",
                "village: quest \"a\", stage \"three\": nobody reaches it");
    }

    @Test
    void severalFilesAreOneBook() {
        QuestBook other = book(
                "{ \"version\": 1, \"quests\": [ { \"id\": \"b\", \"stages\": [ { \"id\": \"s\" } ] } ] }");
        assertThat(book(QuestLogTest.BOOK).with(other).ids()).contains("lantern", "b");
        assertThatThrownBy(() -> other.with(other)).hasMessageContaining("\"b\" is in village and in village");
    }
}
