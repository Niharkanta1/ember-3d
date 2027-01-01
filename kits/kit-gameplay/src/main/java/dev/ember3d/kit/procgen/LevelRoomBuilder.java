package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelLoading;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds streamed rooms from their glTF modules with a {@link LevelLoader}, and socket pieces from the prefabs the
 * rules name (F3-039). A streamed room is made over several frames (F3-176); its entities are listed in the file's
 * order, on which {@link WorldState} relies.
 */
@PublicApi
public final class LevelRoomBuilder implements StagedRoomBuilder {

    /** What a step of a room may take, in ms; what the level makes last is made in one step however long. */
    private static final long STEP_NANOS = 1_000_000L;

    private final LevelLoader loader;
    private final PrefabLibrary prefabs;
    private final ProcgenRules rules;

    /**
     * @throws ProcgenException listing every piece prefab the rules name that the manifest does not list
     */
    public LevelRoomBuilder(LevelLoader loader, PrefabLibrary prefabs, ProcgenRules rules) {
        this.loader = loader;
        this.prefabs = prefabs;
        this.rules = rules;
        List<String> problems = new ArrayList<>();
        for (Piece kind : Piece.values()) {
            String id = rules.piece(kind);
            if (id != null && !prefabs.contains(id)) {
                problems.add("the " + kind.name().toLowerCase(Locale.ROOT) + " piece \"" + id
                        + "\" is not in the manifest");
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cannot build the rules' socket pieces", problems);
        }
    }

    @Override
    public RoomJob start(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement) {
        LevelLoading loading = loader.begin(world, room.module().asset(), placement);
        return new RoomJob() {
            private int first = -1;

            @Override
            public boolean step(IntArray out) {
                if (first < 0) {
                    first = out.size;
                }
                if (!loading.step(System.nanoTime() + STEP_NANOS, out)) {
                    return false;
                }
                out.truncate(first);
                out.addAll(loading.level().entities());
                return true;
            }

            @Override
            public void cancel() {
                // the streamer has destroyed the entities, and there is nothing else
            }
        };
    }

    /** Builds the room in one go. */
    @Override
    public void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
            IntArray out) {
        Level level = loader.load(world, room.module().asset(), placement);
        out.addAll(level.entities());
    }

    @Override
    public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
        String id = rules.piece(kind);
        if (id == null) {
            return World.NONE;
        }
        int e = prefabs.spawn(world, id, x, 0f, z);
        world.get(e, Transform.class).setRotation(yawDegrees, 0f, 0f);
        return e;
    }
}
