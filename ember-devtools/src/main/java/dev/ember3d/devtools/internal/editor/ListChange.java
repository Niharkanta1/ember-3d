package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * What differs between two lists (F3-103): the things that went and those that came, each with its place, a changed one
 * in both.
 */
record ListChange<T>(List<At<T>> before, List<At<T>> after) {

    record At<T>(int index, T value) {
    }

    /**
     * @param key tells the things apart; no two in a list have the same
     * @param same whether two things with the same key are alike in everything
     */
    static <T> ListChange<T> between(List<T> before, List<T> after, Function<T, Object> key, BiPredicate<T, T> same) {
        Map<Object, T> old = new HashMap<>();
        before.forEach(v -> old.put(key.apply(v), v));
        Map<Object, T> stay = new HashMap<>();
        List<Object> order = new ArrayList<>();
        for (T v : after) {
            T was = old.get(key.apply(v));
            if (was != null && (was == v || same.test(was, v))) {
                stay.put(key.apply(v), v);
                order.add(key.apply(v));
            }
        }
        if (!order.equals(before.stream().map(key).filter(stay::containsKey).toList())) {
            stay.clear();   // in another order: all of them are put down again
        }
        return new ListChange<>(others(before, key, stay), others(after, key, stay));
    }

    private static <T> List<At<T>> others(List<T> all, Function<T, Object> key, Map<Object, T> stay) {
        List<At<T>> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (!stay.containsKey(key.apply(all.get(i)))) {
                out.add(new At<>(i, all.get(i)));
            }
        }
        return List.copyOf(out);
    }

    boolean isEmpty() {
        return before.isEmpty() && after.isEmpty();
    }

    /** The same with every thing it holds replaced, for example by a copy. */
    ListChange<T> map(UnaryOperator<T> change) {
        return new ListChange<>(before.stream().map(a -> new At<>(a.index, change.apply(a.value))).toList(),
                after.stream().map(a -> new At<>(a.index, change.apply(a.value))).toList());
    }

    List<T> apply(List<T> now) {
        return swapped(now, before, after);
    }

    List<T> revert(List<T> now) {
        return swapped(now, after, before);
    }

    private static <T> List<T> swapped(List<T> now, List<At<T>> gone, List<At<T>> come) {
        List<T> out = new ArrayList<>(now.size() - gone.size() + come.size());
        int g = 0;
        int c = 0;
        for (int i = 0; i < now.size(); i++) {
            if (g < gone.size() && gone.get(g).index == i) {
                g++;
                continue;
            }
            while (c < come.size() && come.get(c).index == out.size()) {
                out.add(come.get(c++).value);
            }
            out.add(now.get(i));
        }
        while (c < come.size()) {
            out.add(come.get(c++).value);
        }
        return List.copyOf(out);
    }
}
