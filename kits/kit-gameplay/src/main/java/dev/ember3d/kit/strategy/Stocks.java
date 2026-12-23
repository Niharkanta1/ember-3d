package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/** The {@link Stock} of each team (F3-148). */
@PublicApi
public final class Stocks {

    private final EventBus events;
    private final IntMap<Stock> byTeam = new IntMap<>();

    public Stocks(EventBus events) {
        this.events = Objects.requireNonNull(events, "events");
    }

    /** Made empty at the first call. */
    public Stock of(int team) {
        Stock stock = byTeam.get(team);
        if (stock == null) {
            stock = new Stock(team, events);
            byTeam.put(team, stock);
        }
        return stock;
    }
}
