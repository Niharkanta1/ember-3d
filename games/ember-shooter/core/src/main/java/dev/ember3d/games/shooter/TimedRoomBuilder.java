package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.RoomBuilder;
import dev.ember3d.kit.procgen.SectorLayout;
import java.util.Locale;

/** Times each room built by another builder, worst per module (F3-043 measurements: what a streamed room costs). */
final class TimedRoomBuilder implements RoomBuilder {

    private final RoomBuilder builder;
    private final ObjectFloatMap<String> worst = new ObjectFloatMap<>();
    private float worstMillis;
    private String worstModule = "-";
    private int rooms;
    private double totalMillis;

    TimedRoomBuilder(RoomBuilder builder) {
        this.builder = builder;
    }

    @Override
    public void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement, IntArray out) {
        long t0 = System.nanoTime();
        builder.buildRoom(world, layout, room, placement, out);
        float ms = (System.nanoTime() - t0) / 1e6f;
        String module = room.module().asset();
        worst.put(module, Math.max(worst.get(module, 0f), ms));
        if (ms > worstMillis) {
            worstMillis = ms;
            worstModule = module;
        }
        rooms++;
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
