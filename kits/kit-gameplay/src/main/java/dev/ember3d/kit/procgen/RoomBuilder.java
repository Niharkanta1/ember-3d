package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Builds a streamed room's entities and the pieces at its sockets (F3-039). {@link LevelRoomBuilder} is the real one;
 * tests use their own. The {@link WorldStreamer} destroys what it builds, so a builder only creates entities.
 */
@PublicApi
public interface RoomBuilder {

    /** What closes or fills a socket's opening. */
    enum Piece {
        /** A connection between two rooms. */
        DOOR,
        /** A connection with a lock (F3-038's locked special rooms). */
        LOCKED,
        /** An unused socket. */
        CAP,
        /** The door between two sectors. */
        EXIT
    }

    /** Builds the room's entities at {@code placement} and adds them to {@code out}. */
    void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement, IntArray out);

    /**
     * Spawns the piece of that kind at (x, 0, z), turned {@code yawDegrees} about +Y (0 faces +Z, 90 faces +X), and
     * returns it; {@link World#NONE} when the kind has no piece.
     */
    int buildPiece(World world, Piece kind, float x, float z, float yawDegrees);
}
