package dev.ember3d.animation;

import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.animation.internal.AsmFile;
import dev.ember3d.animation.internal.AsmFiles;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.List;
import java.util.Objects;

/**
 * Runs every {@link AnimationStates} in {@code UPDATE} (F3-069) and writes the entity's {@link Animator}, which it adds
 * when there is none. Add it after the systems that set parameters.
 *
 * <p>In each update the first transition of the file that leaves the state and is true is taken, then those that leave
 * the new state are looked at, up to four changes. In its first update an entity only goes to {@code initial}, so that
 * its parameters can be set before they count.
 */
@PublicApi
public final class AnimationStatesSystem extends EntitySystem {

    private static final Log LOG = Log.get("animation");
    private static final int MOST_CHANGES = 4;
    private static final float FADE = 0.15f;

    private final AsmFiles files;
    private final EventBus events;
    /** Files whose transitions went round in a circle, reported once. */
    private final ObjectSet<AsmFile> circles = new ObjectSet<>();

    public AnimationStatesSystem(World world, Assets assets, EventBus events) {
        super(Phase.UPDATE, world.family(AnimationStates.class));
        files = new AsmFiles(assets);
        this.events = Objects.requireNonNull(events, "events");
    }

    @Override
    protected void process(int entity, float delta) {
        AnimationStates s = world().get(entity, AnimationStates.class);
        AsmFile file = s.states == null ? null : files.get(s.states);
        if (file == null) {
            return;
        }
        Animator a = world().get(entity, Animator.class);
        if (a == null) {
            a = world().add(entity, new Animator());
        }
        if (file != s.file) {
            s.bind(file);
        }
        if (s.state == null) {
            enter(entity, s, a, file.initial(), null, 0f);
        } else {
            s.time += delta;
            evaluate(entity, s, a, delta);
        }
        play(s, a);
    }

    private void evaluate(int entity, AnimationStates s, Animator a, float delta) {
        s.values[0] = a.finished ? 1f : 0f;
        if (s.goTo != null) {
            AsmFile.State to = s.file.state(s.goTo);
            if (to == null) {
                LOG.warn("The state machine '" + s.file.id + "' has no state '" + s.goTo + "' to go to (states: "
                        + s.file.stateNames() + ")");
            } else {
                enter(entity, s, a, to, null, s.goFade);
            }
            s.goTo = null;
        }
        AsmFile.State start = s.state;
        int changes = 0;
        AsmFile.Transition t = next(s, delta);
        while (t != null && changes < MOST_CHANGES) {
            t.use(s.values);
            enter(entity, s, a, t.to(), t, fade(t));
            changes++;
            t = next(s, 0f);
        }
        if (t != null && circles.add(s.file)) {
            LOG.warn("The state machine '" + s.file.id + "' went through " + MOST_CHANGES + " states from '"
                    + start.name() + "' in one update and would go on from '" + s.state.name() + "' to '"
                    + t.to().name() + "' by " + t + "; it goes on in the next update");
        }
        for (int i = 1; i < s.values.length; i++) {
            if (s.file.type(i) == AsmFile.Type.TRIGGER) {
                s.values[i] = 0f;
            }
        }
    }

    /** The first transition that may be taken now. */
    private static AsmFile.Transition next(AnimationStates s, float delta) {
        AsmFile.Transition found = null;
        for (AsmFile.Transition t : s.file.leaving(s.state)) {
            boolean holds = t.holds(s.values);
            if (t.after() > 0f) {   // these count on also when another one is taken first
                s.held[t.index()] = holds ? s.held[t.index()] + delta : 0f;
                holds &= s.held[t.index()] >= t.after();
            }
            if (holds && found == null) {
                found = t;
            }
        }
        return found;
    }

    private static float fade(AsmFile.Transition t) {
        return !Float.isNaN(t.fade()) ? t.fade() : !Float.isNaN(t.to().fade()) ? t.to().fade() : FADE;
    }

    private void enter(int entity, AnimationStates s, Animator a, AsmFile.State to, AsmFile.Transition by, float fade) {
        String from = s.state == null ? null : s.state.name();
        s.lastFrom = from;
        s.lastBy = by;
        s.state = to;
        s.time = 0f;
        for (AsmFile.Transition t : s.file.leaving(to)) {
            s.held[t.index()] = 0f;
        }
        s.values[0] = 0f;
        a.finished = false;
        a.fade = fade;
        a.restart();
        events.queue(new AnimationStateChanged(entity, from, to.name()));
    }

    /** Writes what the state plays. */
    private static void play(AnimationStates s, Animator a) {
        AsmFile.State state = s.state;
        a.loop = state.loop();
        List<AsmFile.Clip> clips = state.clips();
        AsmFile.Clip first = clips.get(0);
        if (state.blend() < 0) {
            a.clip = first.clip();
            a.blendClip = null;
            a.blend = 0f;
            a.speed = first.speed();
            return;
        }
        float at = s.values[state.blend()];
        int i = 1;
        while (i < clips.size() - 1 && at > clips.get(i).at()) {
            i++;
        }
        first = clips.get(i - 1);
        AsmFile.Clip second = clips.get(i);
        float share = Math.max(0f, Math.min(1f, (at - first.at()) / (second.at() - first.at())));
        boolean same = first.clip().equals(second.clip());
        a.clip = first.clip();
        a.blendClip = same ? null : second.clip();
        a.blend = same ? 0f : share;
        a.speed = first.speed() + (second.speed() - first.speed()) * share;
    }
}
