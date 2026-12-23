package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * An entry of {@code buildings.json} (F3-148).
 *
 * @param name its key in the file
 * @param width cells along X while it is not turned
 * @param depth cells along Z
 * @param seconds how long one worker builds it
 * @param needs buildings the team must have finished before
 * @param makes units, as named in {@code units.json}
 * @param stores resources that are brought to it
 * @param limits what it adds to the limits of the stock
 * @param room how many more units the team may have
 * @param near how far at most from another building of the team, in metres; 0 for anywhere
 * @param slope how much higher or lower than its middle the ground of a cell may be, in metres
 * @param line whether a row of it is drawn at once, like a wall
 */
@PublicApi
public record BuildingType(String name, String prefab, int width, int depth, Price price, float seconds,
        List<String> needs, List<String> makes, List<String> stores, ObjectIntMap<String> limits, int room, float near,
        float slope, boolean line) {

    /** Cells along X after so many quarter turns. */
    public int width(int quarterTurns) {
        return (quarterTurns & 1) == 0 ? width : depth;
    }

    /** Cells along Z after so many quarter turns. */
    public int depth(int quarterTurns) {
        return (quarterTurns & 1) == 0 ? depth : width;
    }
}
