package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StagedRoomBuilder;
import java.util.Locale;

/** Times the steps of another builder's rooms, worst per module (F3-043: what a streamed room costs a frame). */
final class TimedRoomBuilder implements StagedRoomBuilder {

    private final StagedRoomBuilder builder;
    private final ObjectFloatMap<String> worst = new ObjectFloatMap<>();
    private float worstMillis;
    private String worstModule = "-";
    private int rooms;
    private double totalMillis;

    TimedRoomBuilder(StagedRoomBuilder builder) {
        this.builder = builder;
    }

    @Override
    public RoomJob start(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement) {
        RoomJob job = builder.start(world, layout, room, placement);
        return new RoomJob() {
            @Override
            public boolean step(IntArray out) {
                long t0 = System.nanoTime();
                boolean done = job.step(out);
                count(room.module().asset(), (System.nanoTime() - t0) / 1e6f, done);
                return done;
            }

            @Override
            public void cancel() {
                job.cancel();
            }
        };
    }

    @Override
    public void roomUnloaded(SectorLayout layout, int room) {
        builder.roomUnloaded(layout, room);
    }

    private void count(String module, float ms, boolean done) {
        worst.put(module, Math.max(worst.get(module, 0f), ms));
        if (ms > worstMillis) {
            worstMillis = ms;
            worstModule = module;
        }
        rooms += done ? 1 : 0;
        totalMillis += ms;
    }

    @Override
    public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
        return builder.buildPiece(world, kind, x, z, yawDegrees);
    }

    /** Forgets the numbers so far (after the walk's warm-up rooms). */
    void reset() {
        worst.clear();
        worstMillis = 0f;
        worstModule = "-";
        rooms = 0;
        totalMillis = 0;
    }

    float worstMillis() {
        return worstMillis;
    }

    String worstModule() {
        return worstModule;
    }

    /** Of whole rooms. */
    float averageMillis() {
        return rooms == 0 ? 0f : (float) (totalMillis / rooms);
    }

    /** "room.yard 3.1, room.hall 2.0, ..." */
    String perModule() {
        StringBuilder b = new StringBuilder();
        for (ObjectFloatMap.Entry<String> e : worst) {
            b.append(b.length() == 0 ? "" : ", ").append(e.key.replace("room.", ""))
                    .append(String.format(Locale.ROOT, " %.1f", e.value));
        }
        return b.toString();
    }
}
