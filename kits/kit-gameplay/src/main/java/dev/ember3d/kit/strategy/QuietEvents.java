package dev.ember3d.kit.strategy;

import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import java.util.function.Consumer;

/** A bus nobody hears: the building in the player's hand is not in the game yet. */
final class QuietEvents implements EventBus {

    private static final Subscription NONE = new Subscription() {
        @Override
        public void cancel() {
        }

        @Override
        public boolean isActive() {
            return false;
        }
    };

    @Override
    public <E> Subscription on(Class<E> type, Consumer<E> handler) {
        return NONE;
    }

    @Override
    public <E> Subscription onGlobal(Class<E> type, Consumer<E> handler) {
        return NONE;
    }

    @Override
    public void publish(Object event) {
    }

    @Override
    public void queue(Object event) {
    }

    @Override
    public Subscription monitor(Consumer<Object> monitor) {
        return NONE;
    }
}
