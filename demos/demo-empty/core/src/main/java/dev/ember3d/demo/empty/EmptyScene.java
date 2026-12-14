package dev.ember3d.demo.empty;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.app.Scene;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/**
 * The empty 3D scene (F3-009): a reference grid at the origin, seen by the engine's world camera circling it once
 * every {@link #ORBIT_SECONDS} seconds. In dev mode the average frame time is logged every 5 seconds.
 *
 * <p>Since F3-021 it also loads a test room, {@code levels/room.gltf} (made by {@code make_room.py}): floor, walls and a
 * column drawn from the level's nodes, a crate from a {@code prefab} node, a lamp from a glTF light, and a pawn spawned
 * at the room's {@code player} spawn point. When the level file changes in a dev run (the Blender add-on's live link,
 * F3-037), the level and pawn are loaded again.
 */
final class EmptyScene extends Scene {

    static final float ORBIT_SECONDS = 30f;
    static final float ORBIT_RADIUS = 12f;
    static final float CAMERA_HEIGHT = 6f;

    static final String LEVEL = "level.room";

    private GridRenderSystem gridRenderer;
    private Level level;
    private int pawn = World.NONE;
    private float angle;

    @Override
    protected void enter(EngineContext context) {
        int grid = world().create();
        world().setName(grid, "reference-grid");
        world().add(grid, new Transform());
        world().add(grid, new ReferenceGrid());
        gridRenderer = new GridRenderSystem(world().family(Transform.class, ReferenceGrid.class),
                context.renderer().camera(), context.config().devMode);
        world().addSystem(gridRenderer);
        loadLevel();
        aimCamera();
    }

    private void loadLevel() {
        EngineContext context = context();
        level = new LevelLoader(context.assets(), context.prefabs()).setStrict(context.config().devMode)
                .load(world(), LEVEL);
        IntArray spawns = level.spawnPoints("player", new IntArray());
        if (spawns.size > 0) {
            Vector3 at = world().transforms().getWorldPosition(spawns.first(), new Vector3());
            pawn = context.prefabs().spawn(world(), "prefab.pawn", at.x, at.y, at.z);
            world().setName(pawn, "pawn");
        }
    }

    @Override
    protected boolean onAssetReloaded(AssetReloaded event) {
        if (!LEVEL.equals(event.id())) {
            return false;
        }
        level.unload();
        if (pawn != World.NONE && world().isAlive(pawn)) {
            world().destroy(pawn);
        }
        pawn = World.NONE;
        loadLevel();
        return true;
    }

    @Override
    protected void update(float delta) {
        angle = (angle + 360f * delta / ORBIT_SECONDS) % 360f;
        aimCamera();
    }

    @Override
    protected void exit() {
        gridRenderer.dispose();
    }

    private void aimCamera() {
        PerspectiveCamera camera = context().renderer().camera();
        camera.position.set(MathUtils.sinDeg(angle) * ORBIT_RADIUS, CAMERA_HEIGHT,
                MathUtils.cosDeg(angle) * ORBIT_RADIUS);
        camera.up.set(Vector3.Y);
        camera.lookAt(0f, 0f, 0f);
    }
}
