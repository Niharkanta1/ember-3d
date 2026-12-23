package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/** What a team has, by kind (F3-148). Each change is told by {@link StockChanged}. */
@PublicApi
public final class Stock {

    private final int team;
    private final EventBus events;
    private final ObjectIntMap<String> have = new ObjectIntMap<>();
    private final ObjectIntMap<String> limits = new ObjectIntMap<>();
    private final ObjectIntMap<String> extra = new ObjectIntMap<>();

    public Stock(int team, EventBus events) {
        this.team = team;
        this.events = Objects.requireNonNull(events, "events");
    }

    public int team() {
        return team;
    }

    public int get(String kind) {
        return have.get(kind, 0);
    }

    /** How much there is room for: what {@link #setLimit} says and what buildings add; without a limit, no end. */
    public int limit(String kind) {
        int own = limits.get(kind, -1);
        return own < 0 ? Integer.MAX_VALUE : own + extra.get(kind, 0);
    }

    /** The room without any building; storehouses add to it. */
    public void setLimit(String kind, int amount) {
        limits.put(kind, amount);
    }

    void raiseLimit(String kind, int by) {
        extra.getAndIncrement(kind, 0, by);
    }

    /** Puts in as much as there is room for, and says how much that was. */
    public int add(String kind, int amount) {
        int taken = Math.max(0, Math.min(amount, limit(kind) - get(kind)));
        change(kind, taken);
        return taken;
    }

    /** Makes it this much, whatever there is room for: for the start of a game or a saved one. */
    public void set(String kind, int amount) {
        change(kind, Math.max(0, amount) - get(kind));
    }

    public boolean has(Price price) {
        return missing(price) == null;
    }

    /** The first kind there is too little of; null if it can be paid. */
    public String missing(Price price) {
        for (int i = 0; i < price.size(); i++) {
            if (get(price.kind(i)) < price.amount(i)) {
                return price.kind(i);
            }
        }
        return null;
    }

    /** Pays all of it, or nothing. */
    public boolean tryPay(Price price) {
        if (!has(price)) {
            return false;
        }
        for (int i = 0; i < price.size(); i++) {
            change(price.kind(i), -price.amount(i));
        }
        return true;
    }

    /** Puts back what was paid, also over the limit. */
    public void giveBack(Price price) {
        for (int i = 0; i < price.size(); i++) {
            change(price.kind(i), price.amount(i));
        }
    }

    private void change(String kind, int by) {
        if (by != 0) {
            have.getAndIncrement(kind, 0, by);
            events.publish(new StockChanged(team, kind, get(kind)));
        }
    }
}
