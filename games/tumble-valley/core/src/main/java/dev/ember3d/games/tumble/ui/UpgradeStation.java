package dev.ember3d.games.tumble.ui;

import dev.ember3d.core.Time;
import dev.ember3d.input.Input;
import dev.ember3d.ui.Ui;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The upgrade station at the safe place (F3-093): each upgrade with how often it was taken, what it does and its
 * price; choosing an affordable one buys it and the list shows again. Back closes it.
 */
public final class UpgradeStation {

    /** One upgrade on offer. */
    public record Offer(String name, String text, int stacks, int limit, int scrap, int chips, boolean affordable) {

        /** "Plating 1/3 - +3 health - 24 scrap, 1 chip", or "... - at its limit". */
        public String label() {
            String price = stacks >= limit ? "at its limit"
                    : String.format(Locale.ROOT, "%d scrap%s", scrap, chips > 0 ? ", " + chips
                            + (chips == 1 ? " chip" : " chips") : "");
            return String.format(Locale.ROOT, "%s %d/%d - %s - %s", name, stacks, limit, text, price);
        }
    }

    /** What the station sells. */
    public interface Shop {
        List<Offer> offers();

        /** Buys the offer at {@code index}; false when it cannot. */
        boolean buy(int index);

        /** "Scrap 30, chips 2": what the salvager has. */
        String purse();
    }

    private final Ui ui;
    private final Time time;
    private final Input input;
    private final Shop shop;
    private final Runnable bought;
    private MenuPanel panel;

    /** @param bought runs after each purchase (a sound, a save) */
    public UpgradeStation(Ui ui, Time time, Input input, Shop shop, Runnable bought) {
        this.ui = Objects.requireNonNull(ui, "ui");
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.shop = Objects.requireNonNull(shop, "shop");
        this.bought = Objects.requireNonNull(bought, "bought");
    }

    public boolean isOpen() {
        return panel != null && panel.isOpen();
    }

    public void open() {
        open(0);
    }

    private void open(int focus) {
        close();
        List<Offer> offers = shop.offers();
        panel = MenuPanel.open(ui, time, input, "Upgrades", List.of(shop.purse()), menu -> {
            for (int i = 0; i < offers.size(); i++) {
                int index = i;
                menu.add(offers.get(i).label(), () -> {
                    if (shop.buy(index)) {
                        bought.run();
                        open(index);
                    }
                });
            }
            menu.add("Back", this::close);
        }, this::close);
        panel.menu().focus(Math.min(focus, offers.size()));
    }

    public void close() {
        if (panel != null) {
            panel.close();
            panel = null;
        }
    }

    /** The panel on the screen, or null (tests). */
    public MenuPanel panel() {
        return panel;
    }
}
