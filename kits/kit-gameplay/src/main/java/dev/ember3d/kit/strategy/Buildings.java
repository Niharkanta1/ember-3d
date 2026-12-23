package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.GroundProbe;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.navgrid.NavGrid;
import java.util.Map;
import java.util.Objects;

/**
 * The buildings of all teams (F3-148), in fixed steps: says where one can stand, puts it there, closes its cells, lets
 * it grow with the work done on it, and opens the cells when it is gone. Units that stand where it is put are moved out
 * by {@link GroupMoveSystem}. It also counts what each team has.
 */
@PublicApi
public final class Buildings extends EntitySystem {

    /** What a site has of its health at the start. */
    private static final float FIRST_HEALTH = 0.1f;

    private final NavGrid grid;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final StrategyTypes types;
    private final Stocks stocks;
    private final Array<Placed> all = new Array<>();
    private final IntMap<Placed> byEntity = new IntMap<>();
    private GroundProbe ground;
    private FogSystem fogs;

    static final class Placed {
        int entity;
        EntityRef ref;
        BuildingType type;
        int team;
        int x;
        int z;
        int width;
        int depth;
        float middleX;
        float middleZ;
        float high;
        boolean begun;
        boolean finished;
        Construction site;
        Production production;
        boolean givenUp;
    }

    public Buildings(World world, NavGrid grid, PrefabLibrary prefabs, EventBus events, StrategyTypes types,
            Stocks stocks) {
        super(Phase.FIXED, world.family(Building.class, Transform.class));
        this.grid = Objects.requireNonNull(grid, "grid");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        this.types = Objects.requireNonNull(types, "types");
        this.stocks = Objects.requireNonNull(stocks, "stocks");
    }

    /** For the height of buildings, and to refuse steep ground; null for level ground at 0. */
    public Buildings setGround(GroundProbe ground) {
        this.ground = ground;
        return this;
    }

    /** Teams that have a fog here build only where they have been. */
    public Buildings setFog(FogSystem fogs) {
        this.fogs = fogs;
        return this;
    }

    public NavGrid grid() {
        return grid;
    }

    public StrategyTypes types() {
        return types;
    }

    // ------------------------------------------------------------------------------------------------
    // Placing
    // ------------------------------------------------------------------------------------------------

    /**
     * Whether it can stand there and be paid.
     *
     * @param cellX the cell with the smallest x, as turned
     * @param quarterTurns how often it is turned by 90 degrees
     */
    public BuildCheck check(BuildingType type, int cellX, int cellZ, int quarterTurns, int team) {
        meetNew();
        int w = type.width(quarterTurns);
        int d = type.depth(quarterTurns);
        Refusal[] cells = new Refusal[w * d];
        Refusal first = Refusal.NONE;
        FogOfWar fog = fogs == null ? null : fogs.of(team);
        float level = height(middle(cellX, w, grid.originX()), middle(cellZ, d, grid.originZ()));
        for (int i = 0; i < cells.length; i++) {
            int cx = cellX + i % w;
            int cz = cellZ + i / w;
            Refusal r = Refusal.NONE;
            if (!grid.inside(cx, cz)) {
                r = Refusal.OUTSIDE;
            } else if (fog != null && !fog.explored(grid.centerX(cx), grid.centerZ(cz))) {
                r = Refusal.NOT_EXPLORED;
            } else if (!grid.isWalkable(cx, cz)) {
                r = Refusal.TAKEN;
            } else if (Math.abs(height(grid.centerX(cx), grid.centerZ(cz)) - level) > type.slope()) {
                r = Refusal.TOO_STEEP;
            }
            cells[i] = r;
            first = first == Refusal.NONE ? r : first;
        }
        String missing = "";
        if (first == Refusal.NONE) {
            String need = missingFor(type.needs(), team);
            String kind = stocks.of(team).missing(type.price());
            if (need != null) {
                first = Refusal.NEEDS_BUILDING;
                missing = need;
            } else if (type.near() > 0f && !near(type, cellX, cellZ, w, d, team)) {
                first = Refusal.TOO_FAR;
            } else if (kind != null) {
                first = Refusal.TOO_EXPENSIVE;
                missing = kind;
            }
        }
        return new BuildCheck(first, missing, w, cells);
    }

    /** Pays for it and puts a site there that wants work; {@link World#NONE} if {@link #check} is against it. */
    public int tryPlace(BuildingType type, int cellX, int cellZ, int quarterTurns, int team) {
        if (!check(type, cellX, cellZ, quarterTurns, team).ok() || !stocks.of(team).tryPay(type.price())) {
            return World.NONE;
        }
        int e = put(type, cellX, cellZ, quarterTurns, team);
        Placed p = meet(e, type, team, cellX, cellZ, quarterTurns);
        p.site = world().add(e, new Construction());
        startSite(e, p);
        events.publish(new BuildingPlaced(e, type.name(), team));
        return e;
    }

    /** Puts it there finished and for nothing, whatever {@link #check} says: for the start of a game. */
    public int place(BuildingType type, int cellX, int cellZ, int quarterTurns, int team) {
        int e = put(type, cellX, cellZ, quarterTurns, team);
        finish(e, meet(e, type, team, cellX, cellZ, quarterTurns));
        return e;
    }

    /**
     * Puts a site there for nothing that is built so far already, whatever {@link #check} says: for a saved game.
     *
     * @param progress 0 to below 1
     */
    public int placeSite(BuildingType type, int cellX, int cellZ, int quarterTurns, int team, float progress) {
        int e = put(type, cellX, cellZ, quarterTurns, team);
        Placed p = meet(e, type, team, cellX, cellZ, quarterTurns);
        p.site = world().add(e, new Construction());
        p.site.progress = MathUtils.clamp(progress, 0f, 0.999f);
        startSite(e, p);
        return e;
    }

    /** Components are attached after the system that runs, if one does: nothing here may ask for them. */
    private int put(BuildingType type, int cellX, int cellZ, int quarterTurns, int team) {
        float x = middle(cellX, type.width(quarterTurns), grid.originX());
        float z = middle(cellZ, type.depth(quarterTurns), grid.originZ());
        int e = prefabs.spawn(world(), type.prefab(), x, height(x, z), z, Map.of("Transform.rotation",
                new Quaternion().setEulerAngles(90f * (quarterTurns & 3), 0f, 0f)));
        world().add(e, new Team()).id = team;
        world().add(e, new Building()).type = type.name();
        return e;
    }

    private float middle(int cell, int size, float origin) {
        return origin + (cell + size * 0.5f) * grid.cellSize();
    }

    /** The first cell of a building of so many cells whose middle is to be near {@code at}. */
    int firstCell(float at, int size, float origin) {
        return Math.round((at - origin) / grid.cellSize() - size * 0.5f);
    }

    float height(float x, float z) {
        float h = ground == null ? 0f : ground.heightAt(x, z);
        return Float.isNaN(h) ? 0f : h;
    }

    private boolean near(BuildingType type, int cellX, int cellZ, int w, int d, int team) {
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            if (p.team == team && p.finished) {
                float dx = Math.max(0, Math.max(p.x - (cellX + w), cellX - (p.x + p.width))) * grid.cellSize();
                float dz = Math.max(0, Math.max(p.z - (cellZ + d), cellZ - (p.z + p.depth))) * grid.cellSize();
                if (dx * dx + dz * dz <= type.near() * type.near()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The first of these buildings that the team has not finished; null if it has all. */
    String missingFor(Iterable<String> needs, int team) {
        for (String need : needs) {
            if (count(team, need) == 0) {
                return need;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------
    // What there is
    // ------------------------------------------------------------------------------------------------

    /** How many finished buildings of a type the team has. */
    public int count(int team, String type) {
        meetNew();
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            n += p.team == team && p.finished && p.type.name().equals(type) ? 1 : 0;
        }
        return n;
    }

    /** How many units the finished buildings of the team have room for. */
    public int room(int team) {
        meetNew();
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            n += p.team == team && p.finished ? p.type.room() : 0;
        }
        return n;
    }

    /** All buildings and sites of a team, into {@code out}. */
    public void of(int team, IntArray out) {
        meetNew();
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            int e = p.ref.entity(world());
            if (p.team == team && e != World.NONE) {
                out.add(e);
            }
        }
    }

    /** Takes all buildings away at once, without ruins, prices or events: before those of a saved game are put. */
    public void clear() {
        meetNew();
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            close(p, false);
            if (p.finished) {
                for (ObjectIntMap.Entry<String> more : new ObjectIntMap.Entries<>(p.type.limits())) {
                    stocks.of(p.team).raiseLimit(more.key, -more.value);
                }
            }
            int e = p.ref.entity(world());
            if (e != World.NONE) {
                world().destroy(e);
            }
        }
        all.clear();
        byEntity.clear();
    }

    /** Its type; null for an entity that is no building. */
    public BuildingType type(int building) {
        Placed p = placed(building);
        return p == null ? null : p.type;
    }

    public boolean finished(int building) {
        Placed p = placed(building);
        return p != null && p.finished;
    }

    /** The nearest finished building of the team where this resource is brought; {@link World#NONE} for none. */
    public int store(int team, String resource, float x, float z) {
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            if (p.team == team && p.finished && p.type.stores().contains(resource)) {
                float d = gap(p, x, z);
                int e = p.ref.entity(world());
                if (d < least && e != World.NONE) {
                    least = d;
                    best = e;
                }
            }
        }
        return best;
    }

    /** The nearest site of the team that is not finished; {@link World#NONE} for none within that many metres. */
    public int site(int team, float x, float z, float within) {
        int best = World.NONE;
        float least = within;
        for (int i = 0; i < all.size; i++) {
            Placed p = all.get(i);
            int e = p.ref.entity(world());
            if (p.team == team && !p.finished && e != World.NONE && gap(p, x, z) <= least) {
                least = gap(p, x, z);
                best = e;
            }
        }
        return best;
    }

    /** Metres from a place to the nearest wall of a building; 0 inside. */
    public float gap(int building, float x, float z) {
        Placed p = placed(building);
        return p == null ? Float.MAX_VALUE : gap(p, x, z);
    }

    private float gap(Placed p, float x, float z) {
        float s = grid.cellSize();
        float x0 = grid.originX() + p.x * s;
        float z0 = grid.originZ() + p.z * s;
        float dx = Math.max(0f, Math.max(x0 - x, x - x0 - p.width * s));
        float dz = Math.max(0f, Math.max(z0 - z, z - z0 - p.depth * s));
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * The middle of the open cell round a building that is nearest to a place.
     *
     * @return false if all cells round it are closed
     */
    public boolean beside(int building, float x, float z, Vector2 out) {
        Placed p = placed(building);
        float least = Float.MAX_VALUE;
        for (int cz = p == null ? 0 : p.z - 1; p != null && cz <= p.z + p.depth; cz++) {
            boolean row = cz < p.z || cz == p.z + p.depth;
            for (int cx = p.x - 1; cx <= p.x + p.width; cx += row ? 1 : p.width + 1) {
                if (grid.isWalkable(cx, cz)) {
                    float dx = grid.centerX(cx) - x;
                    float dz = grid.centerZ(cz) - z;
                    if (dx * dx + dz * dz < least) {
                        least = dx * dx + dz * dz;
                        out.set(grid.centerX(cx), grid.centerZ(cz));
                    }
                }
            }
        }
        return least < Float.MAX_VALUE;
    }

    Placed placed(int building) {
        return building == World.NONE || !world().isAlive(building) ? null : byEntity.get(building);
    }

    // ------------------------------------------------------------------------------------------------
    // Work
    // ------------------------------------------------------------------------------------------------

    /** Somebody works on a site in this step; more than one at a time help less and less. */
    public void work(int site, float seconds) {
        Placed p = placed(site);
        if (p != null && p.site != null) {
            p.site.work += seconds;
            p.site.working++;
        }
    }

    /**
     * Gives a site up: the price comes back, less the share that is built already.
     *
     * @return false if it is finished or no building
     */
    public boolean cancel(int site) {
        Placed p = placed(site);
        if (p == null || p.finished || p.givenUp) {
            return false;
        }
        p.givenUp = true;
        stocks.of(p.team).giveBack(p.type.price().share(1f - p.site.progress));
        world().destroy(site);
        return true;
    }

    @Override
    protected void begin() {
        meetNew();
    }

    @Override
    protected void process(int entity, float delta) {
        Placed p = placed(entity);
        Construction site = p == null ? null : p.site;
        if (site == null || p.finished) {
            return;
        }
        startSite(entity, p);
        site.workers = site.working;
        if (site.working > 0) {
            float before = site.progress;
            float help = site.working == 1 ? 1f : (float) Math.pow(site.working, -0.3);
            site.progress = Math.min(1f, before + site.work * help / p.type.seconds());
            Health h = world().get(entity, Health.class);
            if (h != null) {
                site.healthLeft += (site.progress - before) * h.max * (1f - FIRST_HEALTH);
                int whole = (int) site.healthLeft;
                site.healthLeft -= whole;
                h.current = Math.min(h.max, h.current + whole);
            }
            rise(entity, p, site.progress);
        }
        site.work = 0f;
        site.working = 0;
        if (site.progress >= 1f) {
            Health h = world().get(entity, Health.class);
            if (h != null) {   // the last part of a point, so that nobody has to look for a damage that never was
                h.current = Math.min(h.max, h.current + Math.round(site.healthLeft));
            }
            world().remove(entity, Construction.class);
            p.site = null;
            finish(entity, p);
        }
    }

    /** The first look of a site, once its components are there. */
    private void startSite(int entity, Placed p) {
        Transform t = world().get(entity, Transform.class);
        if (p.begun || t == null) {
            return;
        }
        p.begun = true;
        p.high = t.scale.y;
        Health h = world().get(entity, Health.class);
        if (h != null && p.site.progress == 0f) {
            h.current = Math.max(1, Math.round(h.max * FIRST_HEALTH));
        }
        rise(entity, p, p.site.progress);
        t.settle();
    }

    /** It grows out of the ground. */
    private void rise(int entity, Placed p, float progress) {
        world().get(entity, Transform.class).scale.y = p.high * MathUtils.lerp(0.15f, 1f, progress);
    }

    private void finish(int entity, Placed p) {
        p.finished = true;
        if (!p.type.makes().isEmpty()) {
            p.production = world().add(entity, new Production());
        }
        for (ObjectIntMap.Entry<String> more : new ObjectIntMap.Entries<>(p.type.limits())) {
            stocks.of(p.team).raiseLimit(more.key, more.value);
        }
        events.publish(new BuildingFinished(entity, p.type.name(), p.team));
    }

    @Override
    protected void end() {
        for (int i = all.size - 1; i >= 0; i--) {
            Placed p = all.get(i);
            int e = p.ref.entity(world());
            Health h = e == World.NONE ? null : world().get(e, Health.class);
            if (e == World.NONE || h != null && h.dead) {
                all.removeIndex(i);
                byEntity.remove(p.entity);
                lose(p);
            }
        }
    }

    private void lose(Placed p) {
        close(p, false);
        if (p.finished) {
            for (ObjectIntMap.Entry<String> more : new ObjectIntMap.Entries<>(p.type.limits())) {
                stocks.of(p.team).raiseLimit(more.key, -more.value);
            }
        }
        if (p.production != null) {
            p.production.giveAllBack(stocks.of(p.team));
        }
        events.publish(new BuildingGone(p.type.name(), p.team, p.middleX, p.middleZ, p.finished));
    }

    /** Takes in what came with the map. */
    private void meetNew() {
        IntArray entities = family().entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            if (byEntity.containsKey(e) || !world().isAlive(e)) {
                continue;
            }
            Transform t = world().get(e, Transform.class);
            Team team = world().get(e, Team.class);
            BuildingType type = types.building(world().get(e, Building.class).type);
            int turns = MathUtils.round(t.rotation.getYaw() / 90f) & 3;
            Placed p = meet(e, type, team == null ? 0 : team.id,
                    firstCell(t.position.x, type.width(turns), grid.originX()),
                    firstCell(t.position.z, type.depth(turns), grid.originZ()), turns);
            p.site = world().get(e, Construction.class);
            if (p.site == null) {
                finish(e, p);
            }
        }
    }

    private Placed meet(int e, BuildingType type, int team, int cellX, int cellZ, int turns) {
        Placed p = new Placed();
        p.entity = e;
        p.ref = world().ref(e);
        p.type = type;
        p.team = team;
        p.width = type.width(turns);
        p.depth = type.depth(turns);
        p.x = cellX;
        p.z = cellZ;
        p.middleX = middle(cellX, p.width, grid.originX());
        p.middleZ = middle(cellZ, p.depth, grid.originZ());
        all.add(p);
        byEntity.put(e, p);
        close(p, true);
        return p;
    }

    private void close(Placed p, boolean closed) {
        for (int cz = p.z; cz < p.z + p.depth; cz++) {
            for (int cx = p.x; cx < p.x + p.width; cx++) {
                if (closed) {
                    grid.addObstacle(grid.centerX(cx), grid.centerZ(cz), 0.01f);
                } else {
                    grid.removeObstacle(grid.centerX(cx), grid.centerZ(cz), 0.01f);
                }
            }
        }
    }
}
