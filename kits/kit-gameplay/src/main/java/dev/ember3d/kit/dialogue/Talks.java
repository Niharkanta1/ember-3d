package dev.ember3d.kit.dialogue;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.app.EngineContext;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.Input;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Conversations between the player and whoever has a {@link Talker} (F3-132), one at a time:
 * <pre>{@code
 * Talks talks = new Talks(world(), context).bind("give", args -> bag.add(items, (String) args[0], 1));
 * world().addSystem(talks);
 * new TalkView(context.ui(), talks, context.events());
 * context.events().on(Interacted.class, i -> talks.start(i.actor(), i.target()));
 * }</pre>
 * While they talk both are {@link Busy} and look at each other; the world goes on. There is one runner for each story,
 * so what one person is told, another can know; {@link #save} keeps them all. {@code flag(name)} and {@code
 * setFlag(name, value)} are there for every story and read and write the {@link WorldFlags}.
 * <p>The tag {@code #anim:Cheer} plays a clip of the speaker once.
 * <p>Whoever has an {@link Intent} is turned through it, others by their transform.
 */
@PublicApi
public final class Talks extends EntitySystem {

    private static final Log LOG = Log.get("kit.dialogue");

    /** Of the input bindings, on top while they talk, with {@code ui_confirm} and {@code ui_nav}; empty for none. */
    public String inputContext = "ui";
    /** How fast somebody without an {@link Intent} turns to the other, degrees a second. */
    public float turnSpeed = 360f;

    private final Assets assets;
    private final EventBus events;
    private final Strings strings;
    private final Input input;
    private final Map<String, DialogueFunction> functions = new LinkedHashMap<>();
    private final Map<String, Story> stories = new LinkedHashMap<>();
    /** The states of stories that nobody has told since loading. */
    private final Map<String, String> saved = new LinkedHashMap<>();
    private Talk current;
    private boolean actorHeld;
    private boolean otherHeld;
    /** The input context to take away as soon as it is on top. */
    private String pushed = "";
    private final Vector3 here = new Vector3();
    private final Vector3 there = new Vector3();

    /** A story as it is told, and the asset it came from. */
    private static final class Story {
        final String asset;
        final DialogueRunner runner;
        boolean changed;

        Story(String asset, DialogueRunner runner) {
            this.asset = asset;
            this.runner = runner;
        }
    }

    public Talks(World world, EngineContext context) {
        this(world, context.assets(), context.events(), context.strings(), context.input(), context.flags());
    }

    /**
     * Without an engine, for tests.
     *
     * @param strings null: no other languages
     * @param input null: nothing is asked for its context
     */
    public Talks(World world, Assets assets, EventBus events, Strings strings, Input input, WorldFlags flags) {
        super(Phase.FIXED, world.family(Talker.class));
        this.assets = Objects.requireNonNull(assets, "assets");
        this.events = Objects.requireNonNull(events, "events");
        this.strings = strings;
        this.input = input;
        bind("flag", args -> value(flags, (String) args[0]));
        bind("setFlag", args -> {
            set(flags, (String) args[0], args.length > 1 ? args[1] : Boolean.TRUE);
            return null;
        });
        events.on(AssetReloaded.class, e -> {
            for (Story story : stories.values()) {
                story.changed |= story.asset.equals(e.id());
            }
        });
    }

    /**
     * Runs game code for the Ink function {@code EXTERNAL function(...)} of every story, once a call; a second one of
     * the same name replaces the first. Returns this.
     */
    public Talks bind(String function, DialogueFunction body) {
        Objects.requireNonNull(body, "body");
        if (functions.put(function, body) == null) {
            for (Story story : stories.values()) {
                bind(story.runner, function);
            }
        }
        return this;
    }

    private void bind(DialogueRunner runner, String function) {
        runner.bind(function, args -> functions.get(function).call(args));
    }

    /**
     * The story, as far as it has been told. Reads and prepares it the first time, which takes a few milliseconds.
     *
     * @throws IllegalArgumentException if there is no such asset or it is no compiled Ink story
     */
    public DialogueRunner story(String id) {
        String asset = strings == null ? id : strings.localised(id);
        Story known = stories.get(id);
        if (known != null && (!known.changed && known.asset.equals(asset)
                || current != null && current.story == known.runner)) {
            return known.runner;
        }
        DialogueRunner runner = runner(asset);
        String state = known != null ? known.runner.saveState() : saved.get(id);
        if (state != null) {
            try {
                runner.loadState(state);
            } catch (IllegalArgumentException e) {
                LOG.warn("The story " + id + " begins anew, as it no longer fits what was saved: " + e.getMessage());
                runner = runner(asset);
            }
        }
        saved.remove(id);
        stories.put(id, new Story(asset, runner));
        return runner;
    }

    private DialogueRunner runner(String asset) {
        DialogueRunner runner = DialogueRunner.fromAsset(assets, asset);
        for (String function : functions.keySet()) {
            bind(runner, function);
        }
        return runner;
    }

    /**
     * Begins to talk, if the target is a {@link Talker} and nobody talks yet.
     *
     * @return false when nothing began; also when the talker has no knot and the story has nothing more to say
     * @throws IllegalArgumentException for a story or knot that does not exist
     */
    public boolean start(int actor, int target) {
        Talker talker = world().isAlive(target) ? world().get(target, Talker.class) : null;
        if (!enabled || current != null || talker == null || talker.story.isEmpty() || actor == target
                || !world().isAlive(actor)) {
            return false;
        }
        DialogueRunner story = story(talker.story);
        if (!talker.knot.isEmpty()) {
            story.jumpTo(talker.knot);
        } else if (story.isFinished()) {
            return false;
        }
        if (input != null && !inputContext.isEmpty() && pushed.isEmpty()) {
            input.pushContext(inputContext);
            pushed = inputContext;
        }
        Talk talk = new Talk(this, story, actor, target);
        current = talk;
        actorHeld = hold(actor);
        otherHeld = hold(target);
        events.publish(new TalkStarted(actor, target));
        goOn(talk, -1);
        return true;
    }

    /** The conversation that runs, or null. */
    public Talk current() {
        return current;
    }

    void goOn(Talk talk, int choice) {
        if (talk != current) {
            return;   // ended meanwhile
        }
        boolean more;
        try {
            more = talk.advance(choice);
        } catch (IllegalStateException e) {   // the story's fault: the player must not be caught in it
            LOG.error("The conversation with \"" + world().name(talk.other()) + "\" ends: " + e.getMessage(), e);
            more = false;
        }
        if (talk != current) {
            return;   // a function of the story ended it
        }
        if (more) {
            gesture(talk);
            events.publish(new TalkLine(talk.speaking(), talk.text()));
        } else {
            end(talk);
        }
    }

    /** Plays the clip of a line's {@code #anim:} tag, once and over what the speaker does. */
    private void gesture(Talk talk) {
        String clip = talk.tag("anim");
        int who = talk.speaking() == World.NONE ? talk.other() : talk.speaking();
        if (clip == null || !world().isAlive(who) || !world().has(who, Animator.class)) {
            return;
        }
        AnimationLayer layer = world().get(who, AnimationLayer.class);
        (layer == null ? world().add(who, new AnimationLayer()) : layer).play(clip);
    }

    void end(Talk talk) {
        if (talk != current) {
            return;
        }
        current = null;
        release(talk.actor(), actorHeld);
        release(talk.other(), otherHeld);
        popContext();
        events.publish(new TalkEnded(talk.actor(), talk.other()));
    }

    /** False when it was busy already, with something else. */
    private boolean hold(int entity) {
        if (world().has(entity, Busy.class)) {
            return false;
        }
        world().add(entity, new Busy());
        return true;
    }

    private void release(int entity, boolean mine) {
        if (!world().isAlive(entity)) {
            return;
        }
        if (mine) {
            world().remove(entity, Busy.class);
        }
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            intent.faceX = 0f;
            intent.faceZ = 0f;
        }
    }

    private void popContext() {
        if (!pushed.isEmpty() && input.topContext().equals(pushed)) {
            input.popContext();
            pushed = "";
        }
    }

    // ---- Each step ----

    @Override
    protected void begin() {
        if (current == null) {
            popContext();   // a menu was over it when the conversation ended
        } else if (!world().isAlive(current.actor()) || !world().isAlive(current.other())) {
            end(current);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        if (current != null && entity == current.other() && world().isAlive(current.actor())) {
            stand(entity, current.actor(), world().get(entity, Talker.class).turns, delta);
            stand(current.actor(), entity, true, delta);
        }
    }

    private void stand(int entity, int towards, boolean turns, float delta) {
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            intent.moveX = 0f;
            intent.moveZ = 0f;
            intent.firing = false;
        }
        Transform own = world().get(entity, Transform.class);
        if (!turns || own == null || !world().has(towards, Transform.class)) {
            return;
        }
        world().transforms().getWorldPosition(entity, here);
        world().transforms().getWorldPosition(towards, there);
        float x = there.x - here.x;
        float z = there.z - here.z;
        float length = (float) Math.sqrt(x * x + z * z);
        if (length < 1e-3f) {
            return;
        }
        if (intent != null) {
            intent.faceX = x / length;
            intent.faceZ = z / length;
            return;
        }
        own.getForward(here);
        float yaw = MathUtils.atan2(here.x, here.z) * MathUtils.radiansToDegrees;
        float wanted = MathUtils.atan2(x, z) * MathUtils.radiansToDegrees;
        float turn = ((wanted - yaw) % 360f + 540f) % 360f - 180f;
        if (Math.abs(turn) > 0.1f) {
            own.rotate(Vector3.Y, MathUtils.clamp(turn, -turnSpeed * delta, turnSpeed * delta));
        }
    }

    @Override
    protected void removed() {
        current = null;
        popContext();
    }

    // ---- Names and flags ----

    String nameOf(int entity) {
        Talker talker = world().isAlive(entity) ? world().get(entity, Talker.class) : null;
        return talker == null || talker.name.isEmpty() ? ""
                : strings != null && strings.has(talker.name) ? strings.get(talker.name) : talker.name;
    }

    boolean isCalled(int entity, String name) {
        Talker talker = world().isAlive(entity) ? world().get(entity, Talker.class) : null;
        return talker != null && (name.equals(talker.name) || name.equals(nameOf(entity)));
    }

    private static Object value(WorldFlags flags, String name) {
        String text = flags.getString(name, null);
        if (text != null) {
            return text;
        }
        int number = flags.getInt(name, 0);
        return number != 0 || flags.getInt(name, 1) == 0 ? (Object) number : (Object) flags.getBool(name, false);
    }

    private static void set(WorldFlags flags, String name, Object value) {
        if (value instanceof Boolean b) {
            flags.set(name, b);
        } else if (value instanceof Integer i) {
            flags.set(name, i);
        } else if (value instanceof String s) {
            flags.set(name, s);
        } else {
            throw new IllegalArgumentException("setFlag(\"" + name + "\", " + value + "): a flag is true or false, a "
                    + "whole number or a text");
        }
    }

    // ---- Saving ----

    /** Writes how far each story has been told, under its asset ID. */
    public void save(SaveData into) {
        for (Map.Entry<String, String> e : saved.entrySet()) {
            into.set(e.getKey(), e.getValue());
        }
        for (Map.Entry<String, Story> e : stories.entrySet()) {
            into.set(e.getKey(), e.getValue().runner.saveState());
        }
    }

    /**
     * Goes back to what {@link #save} wrote; a story that is not in it begins anew. Ends the conversation that runs.
     * A state that no longer fits its story is dropped with a warning when somebody next tells it.
     */
    public void load(SaveData from) {
        if (current != null) {
            end(current);
        }
        stories.clear();
        saved.clear();
        for (String id : from.keys()) {
            String state = from.getString(id, null);
            if (state != null) {
                saved.put(id, state);
            }
        }
    }
}
