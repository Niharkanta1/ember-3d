package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * One area of generated ground to build (F3-078), from a sector layout by {@link GroundRule#plan}: its place in world
 * samples (every {@link GroundRule#SAMPLE_SPACING} metres, sample 0 at world 0), its theme, its gates and the paths
 * between them, which meet at the hub in the middle. Positions and heights are in millimetres. Immutable.
 *
 * @param minSampleX the world sample of the area's -X edge
 * @param samplesX samples along X, edge rows included; neighbours share their edge row
 * @param hubXMm where the paths meet
 * @param hubHeightMm the paths' height at the hub
 */
@PublicApi
public record AreaPlan(int sectorX, int sectorZ, int room, Theme theme, int minSampleX, int minSampleZ,
        int samplesX, int samplesZ, List<Gate> gates, List<Path> paths, int hubXMm, int hubZMm, int hubHeightMm) {

    public AreaPlan {
        gates = List.copyOf(gates);
        paths = List.copyOf(paths);
    }

    /**
     * A way out of the area: the middle of a cell edge, the side it faces in the world ({@code RoomGrid} sides), the
     * flat pad's height, and what the sector puts there.
     */
    public record Gate(int xMm, int zMm, int side, int heightMm, RoomBuilder.Piece kind) {
    }

    /** A path from one gate to another, through the hub. */
    public record Path(int fromGate, int toGate) {
    }

    /** The world X of the area's -X edge, in metres. */
    public float minX() {
        return minSampleX * GroundRule.SAMPLE_SPACING;
    }

    /** The world Z of the area's -Z edge, in metres. */
    public float minZ() {
        return minSampleZ * GroundRule.SAMPLE_SPACING;
    }

    /** "area 4 of sector (0,1)", for messages. */
    public String name() {
        return "area " + room + " of sector (" + sectorX + "," + sectorZ + ")";
    }
}
