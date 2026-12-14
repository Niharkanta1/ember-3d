package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds streamed rooms from their glTF modules with a {@link LevelLoader}, and socket pieces from the prefabs the
 * rules name (F3-039).
 */
@PublicApi
public final class LevelRoomBuilder implements RoomBuilder {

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
