package dev.ember3d.demo.rpg;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/** What somebody buys and sells, from a {@code shop.*} file: they pay half of what they ask. */
final class Shop {

    /** An item, its price and how many one gets for it. */
    record Offer(String item, int price, int count) {
    }

    final String coin;
    final List<Offer> offers = new ArrayList<>();
    private final Story story;

    Shop(JsonValue json, Story story) {
        this.story = story;
        coin = json.getString("coin");
        for (JsonValue v = json.get("offers").child; v != null; v = v.next) {
            offers.add(new Offer(story.items.get(v.getString("item")).id(), v.getInt("price"), v.getInt("count", 1)));
        }
    }

    Offer offer(String item) {
        for (Offer each : offers) {
            if (each.item().equals(item)) {
                return each;
            }
        }
        return null;
    }

    int pays(Offer offer) {
        return offer.price() / 2;
    }

    boolean buy(String item) {
        Offer offer = offer(item);
        if (offer == null || story.bag().count(coin) < offer.price()) {
            return false;
        }
        story.take(coin, offer.price());
        story.give(item, offer.count());
        return true;
    }

    /** Only what is in the bag, not what is worn. */
    boolean sell(String item) {
        Offer offer = offer(item);
        if (offer == null || pays(offer) == 0 || story.bag().remove(item, offer.count()) == 0) {
            return false;
        }
        story.give(coin, pays(offer));
        return true;
    }
}
