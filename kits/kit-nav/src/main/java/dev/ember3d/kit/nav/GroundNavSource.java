package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaChecks;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.CoverArea;
import dev.ember3d.kit.procgen.CoverTree;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PlaceRules;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.kit.procgen.PrefabFootprints;
import dev.ember3d.kit.procgen.ScatterEntry;
import dev.ember3d.kit.procgen.Scattered;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavTileSource;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * The navmesh tiles of generated ground (F3-099), beside or instead of the grid of {@code GroundNav}: an area's
 * heights, its water as {@link NavAreas#WATER} down to {@link #wadingDepth} and closed below, and, when they are given,
 * the solids of its hand-made place, its scattered props and its trees.
 *
 * <pre>{@code
 * GroundNavSource source = new GroundNavSource(ground, settings)
 *         .setProps(groundBuilder)
 *         .setPlaces(new PhysicsPlaceSolids(prefabs), footprints, maps);
 * source.watchProps(world);
 * NavStreamer streamer = new NavStreamer(mesh, source, builds);
 * ...
 * source.update(dt);   // each frame
 * streamer.update(playerX, playerZ);
 * }</pre>
 *
 * <p>A tile lies over up to four areas and is built with those that are loaded; {@link #version} has the streamer build
 * it again when one more comes or goes, and, with {@link #watchProps}, when a prop is broken or pushed away; without
 * it such a prop stays closed until then.
 */
@PublicApi
public final class GroundNavSource implements NavTileSource {

    private static final float CELL = GroundRule.CELL_SIZE;
    private static final float SPACING = GroundRule.SAMPLE_SPACING;
    /** The sides of the outline that stands for a prop's circle. */
    private static final int SIDES = 8;
    /** How far below and above a prop's height the ground beside it is closed, metres. */
    private static final float PROP_REACH = 1f;
    private static final float[] BOX = {-1f, -1f, -1f, 1f, -1f, -1f, 1f, -1f, 1f, -1f, -1f, 1f, -1f, 1f, -1f, 1f, 1f,
            -1f, 1f, 1f, 1f, -1f, 1f, 1f};
    private static final int[] BOX_SIDES = {0, 1, 2, 0, 2, 3, 4, 6, 5, 4, 7, 6, 0, 5, 1, 0, 4, 5, 1, 6, 2, 1, 5, 6, 2,
            7, 3, 2, 6, 7, 3, 4, 0, 3, 7, 4};

    /** Deeper water is not walked, metres. Ways through a world may need the default: its checks count on it. */
    public float wadingDepth = AreaChecks.MAX_WADE;

    /** A solid box of a place, in the place's frame. */
    private record Box(Matrix4 pose, Vector3 position, float reach, int area) {
    }

    /** A loose prop of a place, in the place's frame. */
    private record Loose(Vector3 position, float radius) {
    }

    private record Solids(List<Box> boxes, List<Loose> loose) {
    }

    private final Ground ground;
    private final float tileSize;
    private final float margin;
    private final float agentRadius;
    private final float cellSize;
    private GroundBuilder props;
    private WatchedProps watched;
    private PlaceSolids solids;
    private PrefabFootprints footprints;
    private Function<String, MapFile> maps;
    private final Map<String, Solids> places = new HashMap<>();

    private final FloatArray vertices = new FloatArray();
    private final IntArray dry = new IntArray();
    private final IntArray wet = new IntArray();
    private final IntArray deep = new IntArray();
    private final List<AreaGround> areas = new ArrayList<>();

    /** @param settings the mesh's */
    public GroundNavSource(Ground ground, NavMeshSettings settings) {
        this.ground = Objects.requireNonNull(ground, "ground");
        if (!(settings.tileSize > 0f)) {
            throw new IllegalArgumentException("Generated ground needs a tiled mesh; set tileSize");
        }
        tileSize = settings.tileSize;
        margin = settings.tileMargin();
        agentRadius = settings.agentRadius;
        cellSize = settings.cellSize;
    }

    /**
     * Keeps the ways off the props and trunks {@code builder} has scattered, by their footprints as the grid does.
     * Returns this.
     */
    public GroundNavSource setProps(GroundBuilder builder) {
        props = Objects.requireNonNull(builder, "builder");
        return this;
    }

    /**
     * Opens the ground again where a scattered prop or a loose one of a place is destroyed or has moved more than
     * 0.5 m, and closes it where that lies now (F3-179). Needs {@link #setProps} before it, and {@link #update} in
     * every frame. A tile is built again at most every 0.5 s, and for props that move one tile in 0.5 s altogether.
     * Trees stay closed. Returns this.
     *
     * @param world where the builder makes its props
     */
    public GroundNavSource watchProps(World world) {
        if (props == null) {
            throw new IllegalStateException("setProps says which props there are; call it before watchProps");
        }
        return watch(Objects.requireNonNull(world, "world"), props::madeOf);
    }

    GroundNavSource watch(World world, Function<AreaGround, List<GroundBuilder.Made>> made) {
        watched = new WatchedProps(world, made, ground, tileSize, agentRadius + cellSize);
        return this;
    }

    /** Looks after the {@link #watchProps watched} props; each frame, before the streamer. */
    public void update(float dt) {
        if (watched != null) {
            watched.update(dt);
        }
    }

    /**
     * Adds the hand-made places' solids: walls, blocks, ramps and stairs, walked on where they are flat enough. An
     * object's {@code nav} word may be {@code block}, {@code ignore} or an area. Moving platforms are left out. Returns
     * this.
     *
     * @param footprints of the prefabs that are no such solid, such as crates; null to walk through those
     * @param maps gives a place's map by its asset ID
     */
    public GroundNavSource setPlaces(PlaceSolids solids, PrefabFootprints footprints, Function<String, MapFile> maps) {
        this.solids = Objects.requireNonNull(solids, "solids");
        this.footprints = footprints;
        this.maps = Objects.requireNonNull(maps, "maps");
        places.clear();
        return this;
    }

    private static int cell(float at) {
        return MathUtils.floor((at + CELL / 2f) / CELL);
    }

    @Override
    public int version(int tileX, int tileZ) {
        int version = 0;
        for (int z = cell(tileZ * tileSize - margin); z <= cell((tileZ + 1) * tileSize + margin); z++) {
            for (int x = cell(tileX * tileSize - margin); x <= cell((tileX + 1) * tileSize + margin); x++) {
                version = version * 31 + ground.versionAt(x * CELL, z * CELL);
            }
        }
        return watched == null ? version : version * 31 + watched.changes(tileX, tileZ);
    }

    /** {@inheritDoc} False until an area under it is loaded. */
    @Override
    public boolean tileInput(int tileX, int tileZ, NavInput out) {
        float x0 = tileX * tileSize - margin;
        float z0 = tileZ * tileSize - margin;
        float x1 = (tileX + 1) * tileSize + margin;
        float z1 = (tileZ + 1) * tileSize + margin;
        areas.clear();
        for (int z = cell(z0); z <= cell(z1); z++) {
            for (int x = cell(x0); x <= cell(x1); x++) {
                AreaGround area = ground.areaAt(x * CELL, z * CELL);
                if (area != null && !areas.contains(area)) {
                    areas.add(area);
                }
            }
        }
        for (AreaGround area : areas) {
            heights(area, x0, z0, x1, z1, out);
            if (solids != null && area.plan().place() != null) {
                place(area, x0, z0, x1, z1, out);
            }
            if (props != null || watched != null) {
                props(area, x0, z0, x1, z1, out);
            }
        }
        areas.clear();   // the builder uses them again
        return out.triangleCount() > 0;
    }

    private void heights(AreaGround area, float x0, float z0, float x1, float z1, NavInput out) {
        int fromX = Math.max(0, MathUtils.floor((x0 - area.minX()) / SPACING));
        int fromZ = Math.max(0, MathUtils.floor((z0 - area.minZ()) / SPACING));
        int toX = Math.min(area.samplesX() - 1, MathUtils.ceil((x1 - area.minX()) / SPACING));
        int toZ = Math.min(area.samplesZ() - 1, MathUtils.ceil((z1 - area.minZ()) / SPACING));
        if (fromX >= toX || fromZ >= toZ) {
            return;
        }
        vertices.clear();
        dry.clear();
        wet.clear();
        deep.clear();
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = fromX; x <= toX; x++) {
                vertices.add(area.minX() + x * SPACING, area.height(x, z), area.minZ() + z * SPACING);
            }
        }
        float level = area.plan().theme().waterLevel();
        int row = toX - fromX + 1;
        for (int z = 0; z < toZ - fromZ; z++) {
            for (int x = 0; x < row - 1; x++) {
                int i = z * row + x;
                // Split from -X, -Z to +X, +Z, as the ground is drawn (F3-078).
                triangle(i, i + row, i + row + 1, level);
                triangle(i, i + row + 1, i + 1, level);
            }
        }
        add(dry, NavAreas.GROUND, out);
        add(wet, NavAreas.WATER, out);
        add(deep, NavAreas.NONE, out);
    }

    private void triangle(int a, int b, int c, float waterLevel) {
        float[] v = vertices.items;
        float depth = waterLevel - (v[a * 3 + 1] + v[b * 3 + 1] + v[c * 3 + 1]) / 3f;
        (depth <= 0f ? dry : depth <= wadingDepth ? wet : deep).add(a, b, c);
    }

    private void add(IntArray triangles, int area, NavInput out) {
        if (triangles.size > 0) {
            out.addTriangles(vertices.items, vertices.size / 3, triangles.items, triangles.size, area);
        }
    }

    private void props(AreaGround area, float x0, float z0, float x1, float z1, NavInput out) {
        if (watched != null) {
            for (WatchedProps.Prop prop : watched.of(area).scattered) {
                if (!prop.gone) {
                    prop(prop.x, prop.y, prop.z, prop.radius, x0, z0, x1, z1, out);
                }
            }
        } else {
            for (Scattered prop : props.scatteredOf(area)) {
                if (prop.layer() == ScatterEntry.Layer.PROP) {
                    prop(prop.x(), prop.y(), prop.z(), prop.radius(), x0, z0, x1, z1, out);
                }
            }
        }
        CoverArea cover = props == null ? null : props.coverOf(area);
        if (cover != null) {
            for (CoverTree tree : cover.trees()) {
                if (tree.trunk() != null) {
                    prop(tree.x(), tree.trunkY(), tree.z(), tree.radius(), x0, z0, x1, z1, out);
                }
            }
        }
    }

    /** Closes a circle and the agent's radius around it: marks do not keep that by themselves. */
    private void prop(float x, float y, float z, float radius, float x0, float z0, float x1, float z1, NavInput out) {
        float r = (radius + agentRadius) / (float) StrictMath.cos(Math.PI / SIDES);
        if (radius <= 0f || x + r < x0 || x - r > x1 || z + r < z0 || z - r > z1) {
            return;
        }
        float[] outline = new float[SIDES * 2];
        for (int i = 0; i < SIDES; i++) {
            double angle = Math.PI * (2 * i + 1) / SIDES;
            outline[i * 2] = x + r * (float) StrictMath.cos(angle);
            outline[i * 2 + 1] = z + r * (float) StrictMath.sin(angle);
        }
        out.markPrism(outline, y - PROP_REACH, y + PROP_REACH, NavAreas.NONE);
    }

    private void place(AreaGround area, float x0, float z0, float x1, float z1, NavInput out) {
        AreaPlan.Place place = area.plan().place();
        Solids of = places.computeIfAbsent(place.rules().id, this::read);
        boolean keep = place.rules().ground == PlaceRules.Ground.KEEP;
        Matrix4 placement = place.placement(new Matrix4());
        Vector3 at = new Vector3();
        for (Box box : of.boxes()) {
            at.set(box.position()).mul(placement);
            if (at.x + box.reach() < x0 || at.x - box.reach() > x1 || at.z + box.reach() < z0
                    || at.z - box.reach() > z1) {
                continue;
            }
            Matrix4 pose = new Matrix4(placement).mul(box.pose());
            if (keep) {
                pose.val[Matrix4.M13] += rise(area, place, at);
            }
            out.addSolid(BOX, 8, BOX_SIDES, BOX_SIDES.length, pose, box.area());
        }
        WatchedProps.Area seen = watched == null ? null : watched.of(area);
        if (seen != null && seen.loose == null) {
            seen.loose = new ArrayList<>();
            for (Loose prop : of.loose()) {
                at.set(prop.position()).mul(placement);
                float y = keep ? at.y + rise(area, place, at) : at.y;
                seen.loose.add(seen.placed(at.x, y, at.z, prop.radius()));
            }
        }
        for (int i = 0; i < of.loose().size(); i++) {
            Loose prop = of.loose().get(i);
            WatchedProps.Prop is = seen == null ? null : seen.loose.get(i);
            if (is != null) {
                if (!is.gone) {
                    prop(is.x, is.y, is.z, prop.radius(), x0, z0, x1, z1, out);
                }
                continue;
            }
            at.set(prop.position()).mul(placement);
            float y = keep ? at.y + rise(area, place, at) : at.y;
            prop(at.x, y, at.z, prop.radius(), x0, z0, x1, z1, out);
        }
    }

    /** How much higher an object of a keep place stands than over the place's floor: it is set on the ground. */
    private static float rise(AreaGround area, AreaPlan.Place place, Vector3 at) {
        return area.heightAtLocal(at.x - area.minX(), at.z - area.minZ()) - place.floorY();
    }

    /** The solids of a place's map. */
    private Solids read(String id) {
        MapFile map = maps.apply(id);
        if (map == null) {
            throw new IllegalArgumentException("There is no map '" + id + "' for its place");
        }
        Solids out = new Solids(new ArrayList<>(), new ArrayList<>());
        Vector3 offset = new Vector3();
        Vector3 half = new Vector3();
        for (MapFile.MapObject object : map.placed()) {
            String word = object.words().getOrDefault("nav", "walk");
            if (word.equals("ignore") || solids.moves(object, new String[1], new Vector3())) {
                continue;
            }
            int area = word.equals("walk") ? NavAreas.GROUND : word.equals("block") ? NavAreas.NONE
                    : NavAreas.find(word);
            if (area < 0) {
                throw new IllegalArgumentException(object.where() + ": nav must be walk, block, ignore or an area"
                        + " (was \"" + word + "\")");
            }
            if (solids.box(object, offset, half)) {
                Matrix4 pose = new Matrix4(object.position(), object.rotation(), new Vector3(1f, 1f, 1f))
                        .translate(offset).scale(half.x, half.y, half.z);
                out.boxes().add(new Box(pose, object.position(), offset.len() + half.len(), area));
            } else if (footprints != null && object.prefab() != null) {
                float radius = radius(object);
                if (radius > 0f) {
                    out.loose().add(new Loose(object.position(), radius));
                }
            }
        }
        return out;
    }

    /** A prefab's footprint; 0 for one without, such as a spawn point or a light. */
    private float radius(MapFile.MapObject object) {
        try {
            return footprints.footprint(object.prefab()).radius()
                    * Math.max(Math.abs(object.scale().x), Math.abs(object.scale().z));
        } catch (IllegalArgumentException e) {
            return 0f;
        }
    }
}
