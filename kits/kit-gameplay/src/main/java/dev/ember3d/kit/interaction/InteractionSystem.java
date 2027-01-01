package dev.ember3d.kit.interaction;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.input.Input;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.kit.common.Busy;

/**
 * Focus and use (F3-047), in {@code UPDATE}: for each {@link Interactor}, the focus is the enabled
 * {@link Interactable} within its range and the actor's facing cone with the highest priority, then the nearest;
 * changes publish {@link InteractionFocus}. Pressing the interactor's action (or holding it for the target's
 * {@code holdSeconds}) publishes {@link Interacted}. With {@link #touchButton(boolean)}, the action's on-screen button
 * shows only while something is in focus.
 */
@PublicApi
public final class InteractionSystem extends EntitySystem {

    private static final Log LOG = Log.get("interaction");

    private final EventBus events;
    private Input input;
    private final PlayerInputs seats;
    private final Family targets;
    private final Vector3 actorAt = new Vector3();
    private final Vector3 targetAt = new Vector3();
    private final Vector3 forward = new Vector3();
    private boolean touchButton;
    private boolean buttonShown = true;

    public InteractionSystem(World world, EventBus events, Input input) {
        this(world, events, input, null);
    }

    /** Several players (F3-180): each actor hears its {@link Interactor#seat}. */
    public InteractionSystem(World world, EventBus events, PlayerInputs seats) {
        this(world, events, seats.input(0), seats);
    }

    private InteractionSystem(World world, EventBus events, Input input, PlayerInputs seats) {
        super(Phase.UPDATE, world.family(Interactor.class, Transform.class));
        this.events = events;
        this.input = input;
        this.seats = seats;
        this.targets = world.family(Interactable.class, Transform.class);
    }

    /** Shows the interactors' action button on the touch controls only while something is in focus. */
    public InteractionSystem touchButton(boolean shown) {
        touchButton = shown;
        return this;
    }

    @Override
    protected void process(int entity, float delta) {
        Interactor actor = world().get(entity, Interactor.class);
        int best = world().has(entity, Busy.class) ? World.NONE : best(entity);
        if (best != actor.focus) {
            actor.focus = best;
            actor.hold = 0f;
            actor.holdDone = false;
            events.publish(new InteractionFocus(entity, best));
        }
        if (seats != null) {
            input = seats.input(actor.seat);
        }
        if (seats == null || input.touchControlsActive()) {   // the button is only one's who plays by touch
            showButton(actor.action, best != World.NONE);
        }
        if (best == World.NONE) {
            return;
        }
        Interactable target = world().get(best, Interactable.class);
        if (target.holdSeconds <= 0f) {
            if (input.justPressed(actor.action)) {
                events.publish(new Interacted(entity, best));
            }
            return;
        }
        if (!input.pressed(actor.action)) {
            actor.hold = 0f;
            actor.holdDone = false;
            return;
        }
        if (actor.holdDone) {
            return;
        }
        actor.hold = Math.min(1f, actor.hold + delta / target.holdSeconds);
        if (actor.hold >= 1f) {
            actor.holdDone = true;
            events.publish(new Interacted(entity, best));
        }
    }

    private int best(int actor) {
        world().transforms().getWorldPosition(actor, actorAt);
        world().get(actor, Transform.class).getForward(forward);
        float fx = forward.x;
        float fz = forward.z;
        float flen = (float) Math.sqrt(fx * fx + fz * fz);
        int best = World.NONE;
        int bestPriority = Integer.MIN_VALUE;
        float bestD2 = Float.MAX_VALUE;
        IntArray all = targets.entities();
        for (int i = 0; i < all.size; i++) {
            int t = all.get(i);
            Interactable it = world().get(t, Interactable.class);
            if (!it.enabled || it.range <= 0f || t == actor) {
                continue;
            }
            world().transforms().getWorldPosition(t, targetAt);
            float dx = targetAt.x - actorAt.x;
            float dz = targetAt.z - actorAt.z;
            float d2 = dx * dx + dz * dz;
            if (d2 > it.range * it.range) {
                continue;
            }
            if (it.cone > 0f && it.cone < 360f && d2 > 1e-6f && flen > 1e-6f) {
                float cos = (dx * fx + dz * fz) / ((float) Math.sqrt(d2) * flen);
                if (cos < MathUtils.cosDeg(it.cone * 0.5f)) {
                    continue;
                }
            }
            if (it.priority > bestPriority || (it.priority == bestPriority && d2 < bestD2)) {
                best = t;
                bestPriority = it.priority;
                bestD2 = d2;
            }
        }
        return best;
    }

    private void showButton(String action, boolean shown) {
        if (!touchButton || shown == buttonShown) {
            return;
        }
        buttonShown = shown;
        try {
            input.setTouchButtonVisible(action, shown);
        } catch (IllegalArgumentException e) {
            touchButton = false;
            LOG.warn("No touch button for " + action + ": " + e.getMessage());
        }
    }
}
