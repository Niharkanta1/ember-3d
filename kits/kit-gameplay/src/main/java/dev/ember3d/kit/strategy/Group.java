package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.selection.Order;

/** Those who carry out one and the same order (F3-146). */
final class Group {

    final Order order;
    final IntArray members = new IntArray();
    Formation formation;
    boolean together;
    WayField way;
    /** Where it goes now; a patrol changes this. */
    float goalX;
    float goalZ;
    float homeX;
    float homeZ;
    boolean hasHome;
    boolean back;
    /** The goal could not be reached; it goes to the nearest place that can. */
    boolean beside;
    boolean dirty = true;
    boolean checked;
    float speed;
    float reach;            // how far the places are from the goal at most
    int arrived;
    float quiet;            // seconds since somebody came nearer

    Group(Order order) {
        this.order = order;
        goalX = order.x();
        goalZ = order.z();
    }
}
