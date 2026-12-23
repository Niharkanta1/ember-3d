package dev.ember3d.kit.strategy;

import dev.ember3d.navgrid.FlowField;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;

/** A flow field of the pool: who uses it, and whether it leads to its goal yet. */
final class WayField {

    final FlowField field;
    int cell = -1;
    int users;
    boolean ready;
    long asked;

    WayField(NavGrid grid, NavAgent agent) {
        field = new FlowField(grid, agent);
    }
}
