package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.List;

/**
 * The conversation that runs now (F3-132): what is said, by whom, and what can be answered.
 * <p>Whose line it is comes from the story: {@code #speaker:name} or {@code Name: text}. {@code player} is the one who
 * began, {@code other} the one spoken to, and the name of a {@link Talker} is theirs. A line without a speaker is a
 * narrator's. For the player's name to be shown, give them a {@link Talker} with a name and without a story.
 */
@PublicApi
public final class Talk {

    /** The speaker who began the conversation, whatever their name. */
    static final String PLAYER = "player";
    /** The speaker who was spoken to, so that people can share lines. */
    static final String OTHER = "other";
    private static final String LEAVE = "leave";

    final DialogueRunner story;
    private final Talks talks;
    private final int actor;
    private final int other;
    private String text = "";
    private int lines;
    private String speaker = "";
    private int speaking = World.NONE;
    private List<String> choices = List.of();

    Talk(Talks talks, DialogueRunner story, int actor, int other) {
        this.talks = talks;
        this.story = story;
        this.actor = actor;
        this.other = other;
    }

    /** Who began it. */
    public int actor() {
        return actor;
    }

    /** Who was spoken to. */
    public int other() {
        return other;
    }

    /** The entity whose line it is, or {@code World.NONE}. */
    public int speaking() {
        return speaking;
    }

    /** The name to show, in the player's language; empty for a narrator. */
    public String speaker() {
        return speaker;
    }

    /** The line without its speaker; empty when there are only choices. */
    public String text() {
        return text;
    }

    /** The value of a {@code #key:value} tag of the line, or null. */
    public String tag(String key) {
        return story.tag(key);
    }

    /** What the player can answer; empty when the conversation just goes on. Not to be changed. */
    public List<String> choices() {
        return choices;
    }

    /** Whether the player may walk away now: the line has the tag {@code #leave}. */
    public boolean canLeave() {
        return story.tags().contains(LEAVE);
    }

    /** Goes on to the next line, or ends after the last one. Does nothing while a choice is asked for. */
    public void next() {
        if (choices.isEmpty()) {
            talks.goOn(this, -1);
        }
    }

    /**
     * Answers.
     *
     * @throws IndexOutOfBoundsException for an index that is not in {@link #choices()}
     */
    public void choose(int index) {
        if (index < 0 || index >= choices.size()) {
            throw new IndexOutOfBoundsException("choice " + index + " (the story offers " + choices.size() + ")");
        }
        talks.goOn(this, index);
    }

    /** Ends it here, whatever is left to say. */
    public void end() {
        talks.end(this);
    }

    /** Counts what was shown; {@link TalkCamera} compares it. */
    int lines() {
        return lines;
    }

    /** Whether there is something new to show; false at the end. */
    boolean advance(int choice) {
        if (choice >= 0) {
            choices = List.of();
            story.choose(choice);
        }
        lines++;
        while (story.canContinue()) {
            story.next();
            if (!story.text().isBlank()) {
                text = story.text();
                say(story.speaker());
                choices = story.canContinue() ? List.of() : List.copyOf(story.choices());
                return true;
            }
        }
        text = "";
        say("");
        choices = List.copyOf(story.choices());
        return !choices.isEmpty();
    }

    private void say(String name) {
        speaking = name.isEmpty() ? World.NONE : name.equals(PLAYER) || talks.isCalled(actor, name) ? actor
                : name.equals(OTHER) || talks.isCalled(other, name) ? other : World.NONE;
        String own = speaking == World.NONE ? "" : talks.nameOf(speaking);
        speaker = !own.isEmpty() ? own : name.equals(PLAYER) || name.equals(OTHER) ? "" : name;
    }
}
