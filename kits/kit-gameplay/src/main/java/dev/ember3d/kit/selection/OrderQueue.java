package dev.ember3d.kit.selection;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;

/**
 * Takes orders (F3-145): the one being carried out and up to {@value #MOST} after it. {@link Orders} fills it; the
 * systems that carry orders out read {@link #now} and call {@link Orders#done} or {@link Orders#failed}.
 */
@PublicApi
public final class OrderQueue {

    /** Orders that can wait. */
    public static final int MOST = 8;

    Order now;
    final Array<Order> next = new Array<>(MOST);
    int serial;

    /** The order being carried out; null for none. */
    public Order now() {
        return now;
    }

    /** Whether the order being carried out is of this kind. */
    public boolean is(String kind) {
        return now != null && now.kind().equals(kind);
    }

    /** Orders that wait. */
    public int waiting() {
        return next.size;
    }

    /** One that waits, the first being 0. */
    public Order waiting(int index) {
        return next.get(index);
    }

    /** Grows with each new order being carried out, also when it equals the one before. */
    public int serial() {
        return serial;
    }

    /** Puts orders back that were saved: the first is carried out, the others wait. */
    public void restore(Iterable<Order> orders) {
        now = null;
        next.clear();
        for (Order o : orders) {
            if (now == null) {
                now = o;
            } else if (next.size < MOST) {
                next.add(o);
            }
        }
        serial++;
    }
}
