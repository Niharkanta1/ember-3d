package dev.ember3d.editor;

import com.badlogic.gdx.math.Vector3;
import java.util.List;

/**
 * What to play (F3-108).
 *
 * @param map the map's asset ID, or null for the whole game
 * @param startAt where the player starts in place of the map's own place, or null
 */
record PlayRequest(String map, Vector3 startAt) {

    /**
     * The map that "Play map" plays, or null when there is none.
     *
     * @param always whether the start map goes before the others
     * @param start the project's start map, or null
     * @param front the map of the tab in front, or null when that is something else
     * @param used the maps used last, the last one first
     */
    static String map(boolean always, String start, String front, List<String> used) {
        if (always && start != null) {
            return start;
        }
        return front != null ? front : used.isEmpty() ? start : used.get(0);
    }
}
