package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * An entry of {@code units.json} (F3-148).
 *
 * @param name its key in the file
 * @param seconds how long it takes to make
 * @param needs buildings the team must have finished before
 * @param room how much it counts towards the number of units a team may have
 */
@PublicApi
public record UnitType(String name, String prefab, Price price, float seconds, List<String> needs, int room) {
}
