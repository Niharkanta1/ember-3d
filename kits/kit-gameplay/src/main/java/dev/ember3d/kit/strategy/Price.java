package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;

/** What something costs, by kind of resource (F3-148). It never changes. */
@PublicApi
public final class Price {

    public static final Price FREE = new Price(new String[0], new int[0]);

    private final String[] kinds;
    private final int[] amounts;

    private Price(String[] kinds, int[] amounts) {
        this.kinds = kinds;
        this.amounts = amounts;
    }

    /** @param pairs kind and amount in turn: {@code Price.of("wood", 50, "gold", 20)} */
    public static Price of(Object... pairs) {
        String[] kinds = new String[pairs.length / 2];
        int[] amounts = new int[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = (String) pairs[2 * i];
            amounts[i] = (Integer) pairs[2 * i + 1];
        }
        return new Price(kinds, amounts);
    }

    static Price parse(JsonValue json) {
        String[] kinds = new String[json.size];
        int[] amounts = new int[json.size];
        int i = 0;
        for (JsonValue v = json.child; v != null; v = v.next) {
            kinds[i] = v.name;
            amounts[i++] = v.asInt();
        }
        return new Price(kinds, amounts);
    }

    /** How many kinds it names. */
    public int size() {
        return kinds.length;
    }

    public String kind(int index) {
        return kinds[index];
    }

    public int amount(int index) {
        return amounts[index];
    }

    /** How much of one kind; 0 if it is not named. */
    public int of(String kind) {
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i].equals(kind)) {
                return amounts[i];
            }
        }
        return 0;
    }

    /** A share of it, rounded down. */
    public Price share(float part) {
        int[] less = new int[amounts.length];
        for (int i = 0; i < less.length; i++) {
            less[i] = (int) (amounts[i] * Math.max(0f, Math.min(1f, part)));
        }
        return new Price(kinds, less);
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < kinds.length; i++) {
            b.append(i == 0 ? "" : ", ").append(amounts[i]).append(' ').append(kinds[i]);
        }
        return b.toString();
    }
}
