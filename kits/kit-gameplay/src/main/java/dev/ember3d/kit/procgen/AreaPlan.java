package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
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
 * @param place the hand-made place set into the area (F3-090), or null
 */
@PublicApi
public record AreaPlan(int sectorX, int sectorZ, int room, Theme theme, int minSampleX, int minSampleZ,
        int samplesX, int samplesZ, List<Gate> gates, List<Path> paths, int hubXMm, int hubZMm, int hubHeightMm,
        Place place) {

    public AreaPlan {
        gates = List.copyOf(gates);
        paths = List.copyOf(paths);
    }

    /** An area without a place. */
    public AreaPlan(int sectorX, int sectorZ, int room, Theme theme, int minSampleX, int minSampleZ, int samplesX,
            int samplesZ, List<Gate> gates, List<Path> paths, int hubXMm, int hubZMm, int hubHeightMm) {
        this(sectorX, sectorZ, room, theme, minSampleX, minSampleZ, samplesX, samplesZ, gates, paths, hubXMm, hubZMm,
                hubHeightMm, null);
    }

    /**
     * Where a hand-made place lies in the world (F3-090): the world position of its footprint's -X, -Z corner as the
     * map has it, how many quarter turns the generator turned it, and its floor's height. Map positions (x, y, z) go
     * to the world by {@link #toWorld}.
     */
    public record Place(PlaceRules rules, int originXMm, int originZMm, int turns, int floorMm) {

        private static final int[] COS = {1, 0, -1, 0};
        private static final int[] SIN = {0, 1, 0, -1};

        /** The turn about +Y in degrees, 0 to 270. */
        public float yawDegrees() {
            return (turns & 3) * 90f;
        }

        /** The floor's height in metres; for keep places the objects stand on the ground instead. */
        public float floorY() {
            return floorMm / 1000f;
        }

        /** The world position of map position (x, y, z): y from the floor. */
        public Vector3 toWorld(float x, float y, float z, Vector3 out) {
            int q = turns & 3;
            return out.set(originXMm / 1000f + COS[q] * x + SIN[q] * z, floorY() + y,
                    originZMm / 1000f - SIN[q] * x + COS[q] * z);
        }

        /** The placement that moves the map's objects into the world: to the corner and floor, turned. */
        public Matrix4 placement(Matrix4 out) {
            return out.setToTranslation(originXMm / 1000f, floorY(), originZMm / 1000f).rotate(Vector3.Y,
                    yawDegrees());
        }

        /**
         * How far world (x, z) millimetres lies inside the footprint, in millimetres: the distance to its nearest edge,
         * 0 or less outside.
         */
        public int insideMm(int x, int z) {
            int q = turns & 3;
            int dx = x - originXMm;
            int dz = z - originZMm;
            int lx = COS[q] * dx - SIN[q] * dz;
            int lz = SIN[q] * dx + COS[q] * dz;
            return Math.min(Math.min(lx, rules.footXMm - lx), Math.min(lz, rules.footZMm - lz));
        }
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
