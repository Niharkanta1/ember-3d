package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/** What a building is making (F3-148); {@link Buildings} adds it, and {@link ProductionSystem} fills and works it. */
@PublicApi
public final class Production {

    /** So many can wait, with the one that is made. */
    public static final int MOST = 8;

    final Array<UnitType> queue = new Array<>(MOST);
    float progress;
    boolean waiting;
    boolean hasPlace;
    float placeX;
    float placeZ;
    EntityRef placeTarget;

    public int size() {
        return queue.size;
    }

    /** The first is the one being made. */
    public UnitType get(int index) {
        return queue.get(index);
    }

    /** Of the first, 0 to 1. */
    public float progress() {
        return progress;
    }

    /** Whether one is ready and waits until the team has room for it. */
    public boolean waiting() {
        return waiting;
    }

    /** Where new units go, as x and z; false if they stay beside the building. */
    public boolean place(Vector2 out) {
        if (hasPlace) {
            out.set(placeX, placeZ);
        }
        return hasPlace;
    }

    void giveAllBack(Stock stock) {
        for (int i = 0; i < queue.size; i++) {
            stock.giveBack(back(i));
        }
        queue.clear();
        progress = 0f;
    }

    Price back(int index) {
        Price price = queue.get(index).price();
        return index == 0 && progress > 0f ? price.share(1f - progress) : price;
    }
}
