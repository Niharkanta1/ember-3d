package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * A room builder whose rooms take several frames (F3-078): {@link WorldStreamer} steps a room's {@link RoomJob}
 * within its frame budget, at least one step a frame, and publishes {@link RoomLoaded} in a step
 * after the last. A room that
 * the streamer drops while it is built is cancelled.
 */
@PublicApi
public interface StagedRoomBuilder extends RoomBuilder {

    /** The steps of one room. */
    interface RoomJob {

        /** Does the next step, adding the entities it makes to {@code out}; true when the room is done. */
        boolean step(IntArray out);

        /** The streamer gave the room up and destroyed the entities in {@code out}; release the rest. */
        void cancel();
    }

    /** Starts building {@code room}; nothing is made until the first step. */
    RoomJob start(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement);

    /** The streamer unloaded a built room and destroyed its entities. */
    default void roomUnloaded(SectorLayout layout, int room) {
    }

    /** Builds the room in one go, all steps at once. */
    @Override
    default void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
            IntArray out) {
        RoomJob job = start(world, layout, room, placement);
        while (!job.step(out)) {
            // the next step
        }
    }
}
