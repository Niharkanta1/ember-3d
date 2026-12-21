package dev.ember3d.nav;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.nav.internal.InputData;

/**
 * Cuts the entities with a {@link MeshObstacle} and a {@code Transform} out of a tiled navmesh, in {@code UPDATE}: when
 * one comes, goes or moves, the tiles it touches are built anew on the nav worker, the longest waiting first. Agents of
 * a {@link NavCrowd} then find their way round it. Until a tile is ready its old one stays.
 *
 * <pre>{@code
 * world.addSystem(new MeshObstacleSystem(world, mesh, levelTiles, builds));
 * world.add(crate, new MeshObstacle()).radius = 0.7f;
 * }</pre>
 *
 * <p>The mesh keeps the agent's radius from obstacles, as from walls. Share the {@link NavBuilds} with the scene's
 * {@link NavStreamer}, if it has one: its tiles then come with their obstacles cut out.
 */
@PublicApi
public final class MeshObstacleSystem extends EntitySystem {

    /** Cosine of half of 15 degrees, for quaternions. */
    private static final float TURNED = (float) Math.cos(Math.toRadians(7.5));
    /** Corners of a cylinder's outline. */
    private static final int CORNERS = 12;
    /** Where an outline's corner lies when a box grows by 1: between a square corner and a round one. */
    private static final float CHAMFER = (float) Math.tan(Math.toRadians(22.5));

    /** An obstacle as the mesh has it, or will once its tiles are built. */
    private static final class Placed {
        private int entity;
        private MeshObstacle obstacle;
        private Transform transform;
        private MeshObstacle.Shape shape;
        private float radius;
        private float height;
        private final Vector3 halfSize = new Vector3();
        private final Vector3 offset = new Vector3();
        private final Vector3 at = new Vector3();
        private final Quaternion rotation = new Quaternion();
        /** What is cut out, the agent's radius included; never changed, as the worker may be reading it. */
        private InputData.Volume volume;
        private float minX;
        private float minZ;
        private float maxX;
        private float maxZ;
    }

    /**
     * Tiles built anew a second, at most; up to half of them at once, so that one obstacle over a corner of four tiles
     * is there soon. What waits is built with the newest positions.
     */
    public int rebuildsPerSecond = 8;

    private final NavMesh mesh;
    private final TileKeeper keeper;
    private final NavMeshSettings settings;
    private final float margin;
    private final Array<Placed> all = new Array<>();
    private final IntMap<Placed> byEntity = new IntMap<>();
    /** Tiles to build anew, the longest waiting first. */
    private final IntArray dirty = new IntArray();
    /** Asked for and not in the mesh yet. */
    private final IntSet rebuilding = new IntSet();
    private final Vector3 at = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Vector3 axis = new Vector3();
    private float budget = 1f;
    private float delta;

    /** Without events. */
    public MeshObstacleSystem(World world, NavMesh mesh, NavTileSource source, NavBuilds builds) {
        this(world, mesh, source, builds, null);
    }

    /**
     * @param source what the tiles are built from, without the obstacles
     * @param events gets {@link NavTilesChanged}; null for none
     */
    public MeshObstacleSystem(World world, NavMesh mesh, NavTileSource source, NavBuilds builds, EventBus events) {
        super(Phase.UPDATE, world.family(MeshObstacle.class, Transform.class));
        this.mesh = mesh;
        settings = mesh.settings();
        if (!settings.tiled()) {
            throw new IllegalStateException("Obstacles need a tiled mesh; set tileSize");
        }
        margin = settings.tileMargin();
        keeper = builds.keeper(mesh, source);
        if (keeper.obstacles != null) {
            throw new IllegalStateException("These builds have a MeshObstacleSystem already");
        }
        keeper.obstacles = this;
        keeper.listen(events);
    }

    /** Tiles whose obstacles are not yet as they should be, those on the worker included. */
    public int dirtyTiles() {
        return dirty.size + rebuilding.size;
    }

    @Override
    protected void begin() {
        delta = 1f / 60f;   // for a frame without obstacles
        for (int i = all.size - 1; i >= 0; i--) {
            Placed p = all.get(i);
            if (!world().isAlive(p.entity) || world().get(p.entity, MeshObstacle.class) != p.obstacle
                    || world().get(p.entity, Transform.class) != p.transform) {
                touch(p);
                all.removeIndex(i);
                byEntity.remove(p.entity);
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        this.delta = delta;
        MeshObstacle o = world().get(entity, MeshObstacle.class);
        world().transforms().getWorldRotation(entity, rotation);
        world().transforms().getWorldPosition(entity, at).add(rotation.transform(axis.set(o.offset)));
        Placed p = byEntity.get(entity);
        if (p == null) {
            p = new Placed();
            p.entity = entity;
            p.obstacle = o;
            p.transform = world().get(entity, Transform.class);
            place(p);   // may refuse it
            all.add(p);
            byEntity.put(entity, p);
            touch(p);
        } else if (changed(p, o)) {
            touch(p);
            place(p);
            touch(p);
        }
    }

    private boolean changed(Placed p, MeshObstacle o) {
        if (!(at.dst2(p.at) <= o.moveThreshold * o.moveThreshold) || p.shape != o.shape) {
            return true;
        }
        if (o.shape == MeshObstacle.Shape.CYLINDER) {
            return p.radius != o.radius || p.height != o.height;
        }
        float dot = p.rotation.x * rotation.x + p.rotation.y * rotation.y + p.rotation.z * rotation.z
                + p.rotation.w * rotation.w;
        return Math.abs(dot) < TURNED || !p.halfSize.equals(o.halfSize);
    }

    /** Works out what an obstacle cuts out where it is now. */
    private void place(Placed p) {
        MeshObstacle o = p.obstacle;
        check(p.entity, o);
        p.shape = o.shape;
        p.radius = o.radius;
        p.height = o.height;
        p.halfSize.set(o.halfSize);
        p.at.set(at);
        p.rotation.set(rotation);
        float[] outline = o.shape == MeshObstacle.Shape.BOX ? box(o.halfSize) : cylinder(o.radius);
        float up = o.shape == MeshObstacle.Shape.BOX ? reach(o.halfSize, 0f, 1f, 0f) : o.height / 2f;
        p.minX = Float.POSITIVE_INFINITY;
        p.minZ = Float.POSITIVE_INFINITY;
        p.maxX = Float.NEGATIVE_INFINITY;
        p.maxZ = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < outline.length; i += 2) {
            p.minX = Math.min(p.minX, outline[i]);
            p.maxX = Math.max(p.maxX, outline[i]);
            p.minZ = Math.min(p.minZ, outline[i + 1]);
            p.maxZ = Math.max(p.maxZ, outline[i + 1]);
        }
        // Ground the agent would hit it from; not a floor as high as its top, right beside it.
        float bottom = at.y - up;
        p.volume = new InputData.Volume(outline, bottom - settings.agentHeight,
                Math.max(bottom, at.y + up - settings.agentClimb), NavAreas.NONE);
    }

    private static void check(int entity, MeshObstacle o) {
        boolean box = o.shape == MeshObstacle.Shape.BOX;
        if (box ? !(o.halfSize.x > 0f && o.halfSize.y > 0f && o.halfSize.z > 0f) : !(o.radius > 0f && o.height > 0f)) {
            throw new IllegalArgumentException("The obstacle of entity " + entity + " needs sizes above 0, not "
                    + (box ? "halfSize " + o.halfSize : "radius " + o.radius + " and height " + o.height));
        }
    }

    private float[] cylinder(float radius) {
        // Its corners lie outside the circle, so its sides touch it.
        float r = (radius + settings.agentRadius) / (float) Math.cos(Math.PI / CORNERS);
        float[] outline = new float[CORNERS * 2];
        for (int i = 0; i < CORNERS; i++) {
            double angle = Math.PI * 2.0 * i / CORNERS;
            outline[i * 2] = at.x + r * (float) Math.cos(angle);
            outline[i * 2 + 1] = at.z + r * (float) Math.sin(angle);
        }
        return outline;
    }

    /** The box, however it lies, from above: a rectangle along the way it faces, its corners cut. */
    private float[] box(Vector3 half) {
        rotation.transform(axis.set(0f, 0f, 1f));
        if (axis.x * axis.x + axis.z * axis.z < 0.01f) {   // it faces up or down
            rotation.transform(axis.set(1f, 0f, 0f));
        }
        float length = (float) Math.sqrt(axis.x * axis.x + axis.z * axis.z);
        float fx = axis.x / length;
        float fz = axis.z / length;
        float ahead = reach(half, fx, 0f, fz);
        float aside = reach(half, fz, 0f, -fx);
        float r = settings.agentRadius;
        float c = r * CHAMFER;
        float[] outline = new float[16];
        corner(outline, 0, fx, fz, ahead + r, aside + c);
        corner(outline, 1, fx, fz, ahead + c, aside + r);
        corner(outline, 2, fx, fz, -ahead - c, aside + r);
        corner(outline, 3, fx, fz, -ahead - r, aside + c);
        corner(outline, 4, fx, fz, -ahead - r, -aside - c);
        corner(outline, 5, fx, fz, -ahead - c, -aside - r);
        corner(outline, 6, fx, fz, ahead + c, -aside - r);
        corner(outline, 7, fx, fz, ahead + r, -aside - c);
        return outline;
    }

    private void corner(float[] outline, int i, float fx, float fz, float ahead, float aside) {
        outline[i * 2] = at.x + fx * ahead + fz * aside;
        outline[i * 2 + 1] = at.z + fz * ahead - fx * aside;
    }

    /** How far the turned box reaches along a direction. */
    private float reach(Vector3 half, float x, float y, float z) {
        float sum = 0f;
        for (int i = 0; i < 3; i++) {
            rotation.transform(axis.set(i == 0 ? half.x : 0f, i == 1 ? half.y : 0f, i == 2 ? half.z : 0f));
            sum += Math.abs(axis.x * x + axis.y * y + axis.z * z);
        }
        return sum;
    }

    /** Has the tiles built anew that an obstacle reaches. */
    private void touch(Placed p) {
        for (int z = mesh.tileZ(p.minZ - margin); z <= mesh.tileZ(p.maxZ + margin); z++) {
            for (int x = mesh.tileX(p.minX - margin); x <= mesh.tileX(p.maxX + margin); x++) {
                int key = NavTilesChanged.pack(x, z);
                if (mesh.mayHave(x, z) && !dirty.contains(key)) {
                    dirty.add(key);
                }
            }
        }
    }

    /** Adds what is cut out of a tile to its input. */
    void cut(int tileX, int tileZ, NavInput input) {
        float x = tileX * settings.tileSize;
        float z = tileZ * settings.tileSize;
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            if (p.maxX >= x - margin && p.minX <= x + settings.tileSize + margin && p.maxZ >= z - margin
                    && p.minZ <= z + settings.tileSize + margin) {
                input.data.volumes.add(p.volume);
            }
        }
    }

    @Override
    protected void end() {
        budget = Math.min(Math.max(1f, rebuildsPerSecond / 2f), budget + rebuildsPerSecond * delta);
        for (int i = 0; i < dirty.size; ) {
            int key = dirty.get(i);
            if (keeper.building(key)) {   // with older obstacles: once more when it is done
                i++;
            } else if (!keeper.holds(key)) {   // built with them when it is streamed in
                dirty.removeIndex(i);
            } else if (budget >= 1f) {
                budget--;
                dirty.removeIndex(i);
                keeper.build(key);
                if (keeper.building(key)) {
                    rebuilding.add(key);
                }
            } else {
                break;
            }
        }
        keeper.collect(1);
        IntSet.IntSetIterator waiting = rebuilding.iterator();
        while (waiting.hasNext) {
            if (!keeper.building(waiting.next())) {
                waiting.remove();
            }
        }
        keeper.tell();
    }

    @Override
    protected void removed() {
        all.clear();
        byEntity.clear();
        dirty.clear();
        rebuilding.clear();
        keeper.obstacles = null;
    }
}
