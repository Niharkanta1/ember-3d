package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.GroundProbe;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavPath;
import dev.ember3d.navgrid.PathFinder;
import java.util.Objects;

/**
 * Moves all {@link Unit}s, in fixed steps (F3-146). Those with the same order walk as a group on one flow field and
 * take their places in a {@link Formation}; whoever stands makes way for those who walk. It carries out the orders
 * {@code move}, {@code patrol} and {@code hold}, and the walking of {@code attack-move}.
 *
 * <p>Other systems send single units with {@link #walk} and {@link #stand}, which go before the group until
 * {@link #release}. They find their own ways, a few searches a step.
 *
 * <p>The words {@code LINE}, {@code BLOCK}, {@code WEDGE} or {@code LOOSE} in an order's detail choose the formation,
 * {@code together} makes the group as slow as its slowest: {@link #march}.
 */
@PublicApi
public final class GroupMoveSystem extends EntitySystem {

    /** Groups on the way at once that share a flow field; more find their ways one by one. */
    static final int FIELDS = 16;
    /** Cells that all fields together go over in a step (S3-05). */
    static final int CELLS_A_STEP = 800;
    /** Searches for single ways in a step. */
    static final int PATHS_A_STEP = 2;
    private static final float BUCKET = 2f;
    /** After so many seconds without getting on, one sent by itself slips through the others for so many. */
    private static final float JAM = 2.5f;
    private static final float SLIP = 1.5f;
    /** The order's word for as slow as the slowest. */
    private static final String TOGETHER = "together";

    /** Where an order names no formation. */
    public Formation formation = Formation.BLOCK;

    private final NavGrid grid;
    private final NavAgent agent;
    private final Orders orders;
    private final PathFinder finder;
    private final Array<WayField> fields = new Array<>();
    private final Array<Group> groups = new Array<>();
    private final IntArray waiting = new IntArray();
    private GroundProbe ground;
    private long step;
    private float delta;

    private int count;
    private int[] entity = new int[64];
    private Unit[] unit = new Unit[64];
    private float[] x = new float[64];
    private float[] z = new float[64];
    private float[] wantX = new float[64];
    private float[] wantZ = new float[64];
    private float[] wantSpeed = new float[64];
    private int[] next = new int[64];
    private final int[] head;
    private final int across;
    private final int down;
    private final Vector2 way = new Vector2();
    private final Vector2 spot = new Vector2();
    private final IntArray order = new IntArray();
    private final Array<Unit> sorted = new Array<>();
    private int[] flood;
    private int[] floodQueue;
    private int floodStamp;

    public GroupMoveSystem(World world, NavGrid grid, Orders orders) {
        this(world, grid, null, orders);
    }

    /** @param agent what the units can climb, for a grid with heights; null for level ground */
    public GroupMoveSystem(World world, NavGrid grid, NavAgent agent, Orders orders) {
        super(Phase.FIXED, world.family(Unit.class, Transform.class));
        this.grid = Objects.requireNonNull(grid, "grid");
        this.agent = agent;
        this.orders = Objects.requireNonNull(orders, "orders");
        finder = new PathFinder(grid);
        across = (int) (grid.width() * grid.cellSize() / BUCKET) + 1;
        down = (int) (grid.depth() * grid.cellSize() / BUCKET) + 1;
        head = new int[across * down];
    }

    /** The ground's height, which units are put on; null (the default) leaves their height as it is. */
    public GroupMoveSystem setGround(GroundProbe ground) {
        this.ground = ground;
        return this;
    }

    public NavGrid grid() {
        return grid;
    }

    /** An order to go somewhere in a formation: {@code kind} is move, attack-move or patrol, {@code yaw} may be NaN. */
    public static Order march(String kind, float x, float z, Formation formation, float yaw, boolean together) {
        return new Order(kind, x, z, null, yaw, formation.name() + (together ? " " + TOGETHER : ""));
    }

    // ------------------------------------------------------------------------------------------------
    // Single units, for other systems
    // ------------------------------------------------------------------------------------------------

    /**
     * Sends one unit to within {@code within} metres of a place, whatever its order says. A place inside a building
     * is fine: it goes to the open ground nearest to it. Calling it again with nearly the same place costs nothing.
     */
    public void walk(int unit, float toX, float toZ, float within) {
        Unit u = world().get(unit, Unit.class);
        if (u == null) {
            return;
        }
        float dx = toX - u.ownX;
        float dz = toZ - u.ownZ;
        boolean same = u.own && !u.firm && dx * dx + dz * dz < 0.25f;
        u.within = within;
        if (same) {
            u.ownX = toX;
            u.ownZ = toZ;
            return;
        }
        boolean near = u.own && !u.firm && dx * dx + dz * dz < 9f && u.path != null && u.path.size() > 0;
        u.own = true;
        u.firm = false;
        u.ownX = toX;
        u.ownZ = toZ;
        u.ownThere = false;
        u.ownFailed = false;
        u.ownBest = Float.MAX_VALUE;
        u.ownAge = 0f;
        u.faceYaw = Float.NaN;
        u.lineAge = near ? u.lineAge : 0f;
        if (!near && u.path != null) {
            u.path.clear();
        }
        u.pathVersion = near ? u.pathVersion : -1;
    }

    /**
     * Keeps one unit where it is until {@link #release} or {@link #walk}; nobody pushes it away.
     *
     * @param faceX what it turns to; NaN leaves it as it is
     */
    public void stand(int unit, float faceX, float faceZ) {
        Unit u = world().get(unit, Unit.class);
        if (u == null) {
            return;
        }
        u.own = true;
        u.firm = true;
        u.ownThere = true;
        u.ownFailed = false;
        if (!Float.isNaN(faceX)) {
            Transform t = world().get(unit, Transform.class);
            float dx = faceX - t.position.x;
            float dz = faceZ - t.position.z;
            if (dx * dx + dz * dz > 1e-4f) {
                u.faceYaw = MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees;
            }
        }
    }

    /** Ends {@link #walk} and {@link #stand}: it goes on with its group, or stands. */
    public void release(int unit) {
        Unit u = world().get(unit, Unit.class);
        if (u != null && u.own) {
            u.own = false;
            u.firm = false;
            u.bestAge = 0f;
            u.best = Float.MAX_VALUE;
            u.lineAge = 0f;
            newWay(u);
        }
    }

    /** Whether the last {@link #walk} has brought it there. */
    public boolean arrived(int unit) {
        Unit u = world().get(unit, Unit.class);
        return u != null && u.own && u.ownThere;
    }

    /** Whether the last {@link #walk} cannot get there, or no nearer. */
    public boolean failed(int unit) {
        Unit u = world().get(unit, Unit.class);
        return u != null && u.own && u.ownFailed;
    }

    /** Degrees; how far it still has to turn towards what {@link #stand} named. */
    public float turnLeft(int unit) {
        Unit u = world().get(unit, Unit.class);
        return u == null || Float.isNaN(u.faceYaw) ? 0f : Math.abs(wrap(u.faceYaw - u.yaw));
    }

    /** Groups on the way, for tests and debugging. */
    public int groups() {
        return groups.size;
    }

    // ------------------------------------------------------------------------------------------------
    // The step
    // ------------------------------------------------------------------------------------------------

    @Override
    protected void begin() {
        step++;
        gather();
        readOrders();
        for (int i = groups.size - 1; i >= 0; i--) {
            Group g = groups.get(i);
            if (g.members.isEmpty()) {
                leave(g);
                groups.removeIndex(i);
            } else if (g.dirty) {
                plan(g);
            }
        }
        makeFields();
        findPaths();
    }

    @Override
    protected void process(int e, float seconds) {
        delta = seconds;
    }

    @Override
    protected void end() {
        java.util.Arrays.fill(head, -1);
        for (int i = 0; i < count; i++) {
            int b = bucket(x[i], z[i]);
            next[i] = head[b];
            head[b] = i;
        }
        for (int i = 0; i < groups.size; i++) {
            groups.get(i).arrived = 0;
            groups.get(i).quiet += delta;
        }
        for (int i = 0; i < count; i++) {
            wish(i, unit[i], delta);
        }
        for (int i = 0; i < count; i++) {
            steer(i, unit[i], delta);
        }
        for (int i = 0; i < count; i++) {
            write(i, unit[i], delta);
        }
        for (int i = 0; i < groups.size; i++) {
            finish(groups.get(i));
        }
    }

    private void gather() {
        IntArray all = family().entities();
        count = all.size;
        if (count > entity.length) {
            int size = Math.max(count, entity.length * 2);
            entity = new int[size];
            unit = new Unit[size];
            x = new float[size];
            z = new float[size];
            wantX = new float[size];
            wantZ = new float[size];
            wantSpeed = new float[size];
            next = new int[size];
        }
        for (int i = 0; i < count; i++) {
            int e = all.get(i);
            Unit u = world().get(e, Unit.class);
            Transform t = world().get(e, Transform.class);
            entity[i] = e;
            unit[i] = u;
            x[i] = t.position.x;
            z[i] = t.position.z;
            u.index = i;
            if (!u.started) {
                u.started = true;
                u.yaw = t.rotation.getYaw();
            }
        }
        for (int i = count; i < unit.length; i++) {
            unit[i] = null;
        }
    }

    private void readOrders() {
        for (int i = 0; i < groups.size; i++) {
            groups.get(i).members.clear();
        }
        for (int i = 0; i < count; i++) {
            Unit u = unit[i];
            OrderQueue q = world().get(entity[i], OrderQueue.class);
            if (q != null && q.serial() != u.serial) {
                u.serial = q.serial();
                u.group = null;
                u.arrived = false;
                Order now = q.now();
                if (now != null && (now.is(Order.MOVE) || now.is(Order.ATTACK_MOVE) || now.is(Order.PATROL))) {
                    u.group = groupOf(now);
                    u.group.dirty = true;
                }
            }
            if (u.group != null) {
                u.group.members.add(i);
            }
        }
    }

    private Group groupOf(Order order) {
        for (int i = 0; i < groups.size; i++) {
            if (groups.get(i).order == order) {
                return groups.get(i);
            }
        }
        Group g = new Group(order);
        g.formation = Formation.in(order.detail(), formation);
        g.together = order.detail().contains(TOGETHER);
        groups.add(g);
        return g;
    }

    // ------------------------------------------------------------------------------------------------
    // Groups: places, fields, arriving
    // ------------------------------------------------------------------------------------------------

    /** Gives each member a place around the goal, ranks from the front, so that their ways do not cross. */
    private void plan(Group g) {
        g.dirty = false;
        g.checked = false;
        g.quiet = 0f;
        float cx = 0f;
        float cz = 0f;
        float radius = 0f;
        g.speed = Float.MAX_VALUE;
        sorted.clear();
        for (int k = 0; k < g.members.size; k++) {
            int i = g.members.get(k);
            cx += x[i];
            cz += z[i];
            radius = Math.max(radius, unit[i].radius);
            g.speed = Math.min(g.speed, unit[i].speed * unit[i].pace);
            sorted.add(unit[i]);
        }
        int n = g.members.size;
        cx /= n;
        cz /= n;
        if (!g.hasHome) {
            g.hasHome = true;
            g.homeX = cx;
            g.homeZ = cz;
        }
        float yaw = g.order.yaw();
        if (Float.isNaN(yaw) || g.order.is(Order.PATROL)) {
            float dx = g.goalX - cx;
            float dz = g.goalZ - cz;
            yaw = dx * dx + dz * dz < 0.01f ? unit[g.members.first()].yaw
                    : MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees;
        }
        float ax = MathUtils.sinDeg(yaw);   // ahead
        float az = MathUtils.cosDeg(yaw);
        for (int k = 0; k < n; k++) {   // the slots of the front go to those who are ahead, within their rank
            Unit u = sorted.get(k);
            u.slotX = (x[u.index] - cx) * ax + (z[u.index] - cz) * az;
            u.slotZ = -(x[u.index] - cx) * az + (z[u.index] - cz) * ax;   // to the right, seen from above
        }
        sort(0, n, true);
        float gap = radius * 2.75f;
        int ranks = 0;
        for (int from = 0; from < n; ranks++) {
            from += Math.min(n - from, g.formation.width(ranks, n));
        }
        float middle = (ranks - 1) / 2f * g.formation.spacing();
        int rank = 0;
        g.reach = 0f;
        for (int from = 0; from < n; rank++) {
            int width = Math.min(n - from, g.formation.width(rank, n));
            sort(from, from + width, false);
            for (int k = 0; k < width; k++) {
                Unit u = sorted.get(from + k);
                g.formation.place(rank, k, width, spot);
                float side = spot.x * gap;
                float ahead = (spot.y + middle) * gap;
                u.slotX = g.goalX + ax * ahead - az * side;
                u.slotZ = g.goalZ + az * ahead + ax * side;
                g.reach = Math.max(g.reach, Math.abs(ahead) + Math.abs(side));
                u.arrived = false;
                u.best = Float.MAX_VALUE;
                u.bestAge = 0f;
                u.lineAge = 0f;
                u.faceYaw = yaw;
            }
            from += width;
        }
        WayField before = g.way;
        g.way = n >= 3 ? take(g.goalX, g.goalZ) : null;
        if (before != null) {
            before.users--;
        }
        for (int k = 0; g.way == null && k < n; k++) {
            newWay(unit[g.members.get(k)]);
        }
    }

    /** By rank and how far ahead, or from left to right; insertion, as they are few and nearly in order. */
    private void sort(int from, int to, boolean ahead) {
        for (int i = from + 1; i < to; i++) {
            Unit u = sorted.get(i);
            int k = i - 1;
            while (k >= from && behind(sorted.get(k), u, ahead)) {
                sorted.set(k + 1, sorted.get(k));
                k--;
            }
            sorted.set(k + 1, u);
        }
    }

    private static boolean behind(Unit a, Unit b, boolean ahead) {
        if (ahead) {
            return a.rank != b.rank ? a.rank > b.rank : a.slotX < b.slotX;
        }
        return a.slotZ > b.slotZ;
    }

    private WayField take(float gx, float gz) {
        int cell = grid.cellZ(gz) * grid.width() + grid.cellX(gx);
        WayField free = null;
        for (int i = 0; i < fields.size; i++) {
            WayField f = fields.get(i);
            if (f.cell == cell) {
                f.users++;
                f.asked = step;
                return f;
            }
            if (f.users == 0 && (free == null || f.asked < free.asked)) {
                free = f;
            }
        }
        if ((free == null || free.cell >= 0) && fields.size < FIELDS) {
            free = new WayField(grid, agent);
            fields.add(free);
        }
        if (free != null) {
            free.cell = cell;
            free.users = 1;
            free.ready = false;
            free.asked = step;
            free.field.setGoal(gx, gz);
        }
        return free;
    }

    private void leave(Group g) {
        if (g.way != null) {
            g.way.users--;
            g.way = null;
        }
    }

    /** The field asked for first is made first, so that somebody can go soon. */
    private void makeFields() {
        WayField oldest = null;
        for (int i = 0; i < fields.size; i++) {
            WayField f = fields.get(i);
            if (f.users == 0 || !f.field.isPending() && f.ready) {
                continue;
            }
            // one that still leads there waits for those that do not
            if (oldest == null || (oldest.ready && !f.ready) || oldest.ready == f.ready && f.asked < oldest.asked) {
                oldest = f;
            }
        }
        if (oldest == null) {
            return;
        }
        if (oldest.field.update(CELLS_A_STEP)) {
            oldest.ready = true;
            oldest.asked = step;
            for (int i = 0; i < groups.size; i++) {
                if (groups.get(i).way == oldest) {
                    groups.get(i).checked = false;
                }
            }
        }
    }

    /** Once its field is made: a goal nobody can reach is changed for the nearest place, bad places are moved. */
    private void check(Group g) {
        g.checked = true;
        for (int k = 0; k < g.members.size; k++) {   // the way round is longer than the line it was measured by so far
            Unit u = unit[g.members.get(k)];
            u.best = Float.MAX_VALUE;
            u.bestAge = 0f;
        }
        int first = g.members.first();
        if (!g.beside && !g.way.field.reachable(x[first], z[first])) {
            if (nearestReachable(x[first], z[first], g.goalX, g.goalZ)) {
                g.beside = true;
                g.goalX = spot.x;
                g.goalZ = spot.y;
                g.dirty = true;
            }
            return;
        }
        for (int k = 0; k < g.members.size; k++) {
            Unit u = unit[g.members.get(k)];
            float far = g.way.field.distance(u.slotX, u.slotZ);
            float line = (float) Math.sqrt(Vector2.dst2(u.slotX, u.slotZ, g.goalX, g.goalZ));
            if (u.arrived || far <= line * 1.5f + 4f && fits(u.slotX, u.slotZ, margin(u))) {
                continue;
            }
            openPlace(g, u);
        }
    }

    /** The free place nearest to the one meant for it that the group can reach. */
    private void openPlace(Group g, Unit u) {
        int cx = grid.cellX(u.slotX);
        int cz = grid.cellZ(u.slotZ);
        float best = Float.MAX_VALUE;
        int most = (int) (g.reach / grid.cellSize()) + 6;
        float toX = u.slotX;
        float toZ = u.slotZ;
        for (int r = 0; r <= most && best == Float.MAX_VALUE; r++) {
            for (int nz = cz - r; nz <= cz + r; nz++) {
                for (int nx = cx - r; nx <= cx + r; nx++) {
                    if (Math.max(Math.abs(nx - cx), Math.abs(nz - cz)) != r || !grid.isWalkable(nx, nz)) {
                        continue;
                    }
                    float px = grid.centerX(nx);
                    float pz = grid.centerZ(nz);
                    float d = Vector2.dst2(px, pz, toX, toZ);
                    if (d < best && !taken(g, u, px, pz) && g.way.field.distance(px, pz) < 3f * g.reach + 12f) {
                        best = d;
                        u.slotX = px;
                        u.slotZ = pz;
                    }
                }
            }
        }
        u.lineAge = 0f;
    }

    private boolean taken(Group g, Unit but, float px, float pz) {
        for (int k = 0; k < g.members.size; k++) {
            Unit o = unit[g.members.get(k)];
            float room = o.radius + but.radius;
            if (o != but && Vector2.dst2(o.slotX, o.slotZ, px, pz) < room * room) {
                return true;
            }
        }
        return false;
    }

    /** Writes the place nearest to (gx, gz) that can be walked to from (fx, fz) into {@link #spot}. */
    private boolean nearestReachable(float fx, float fz, float gx, float gz) {
        int w = grid.width();
        if (flood == null) {
            flood = new int[w * grid.depth()];
            floodQueue = new int[flood.length];
        }
        floodStamp++;
        int sx = grid.cellX(fx);
        int sz = grid.cellZ(fz);
        if (!grid.inside(sx, sz)) {
            return false;
        }
        int read = 0;
        int write = 0;
        floodQueue[write++] = sz * w + sx;
        flood[sz * w + sx] = floodStamp;
        float best = Float.MAX_VALUE;
        while (read < write) {
            int c = floodQueue[read++];
            int cx = c % w;
            int cz = c / w;
            float px = grid.centerX(cx);
            float pz = grid.centerZ(cz);
            float d = Vector2.dst2(px, pz, gx, gz);
            if (d < best && grid.isWalkable(cx, cz)) {
                best = d;
                spot.set(px, pz);
            }
            for (int i = 0; i < 4; i++) {
                int nx = cx + (i == 0 ? 1 : i == 1 ? -1 : 0);
                int nz = cz + (i == 2 ? 1 : i == 3 ? -1 : 0);
                if (grid.isWalkable(nx, nz) && flood[nz * w + nx] != floodStamp) {
                    flood[nz * w + nx] = floodStamp;
                    floodQueue[write++] = nz * w + nx;
                }
            }
        }
        return best < Float.MAX_VALUE;
    }

    /** Ends the order of a group when all are there, or most are and the rest gets no nearer. */
    private void finish(Group g) {
        int n = g.members.size;
        boolean most = g.arrived >= n * 0.6f && g.quiet > 1.5f;
        boolean hopeless = g.quiet > 8f;
        if (n == 0 || g.dirty || !(g.arrived == n || most || hopeless)) {
            return;
        }
        if (g.order.is(Order.PATROL)) {
            g.back = !g.back;
            g.goalX = g.back ? g.homeX : g.order.x();
            g.goalZ = g.back ? g.homeZ : g.order.z();
            g.beside = false;
            g.dirty = true;
            return;
        }
        order.clear();
        for (int k = 0; k < n; k++) {
            Unit u = unit[g.members.get(k)];
            order.add(entity[u.index]);
            u.group = null;
            u.state = u.arrived || u.own ? u.state : Unit.State.STANDING;
        }
        g.members.clear();
        for (int k = 0; k < order.size; k++) {
            int e = order.get(k);
            if (!world().isAlive(e)) {
                continue;
            }
            if (g.beside || hopeless && !most && !world().get(e, Unit.class).arrived) {
                orders.failed(e);
            } else {
                orders.done(e);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Ways of their own
    // ------------------------------------------------------------------------------------------------

    private void newWay(Unit u) {
        u.pathVersion = -1;
        if (u.path != null) {
            u.path.clear();
        }
    }

    private void findPaths() {
        int left = PATHS_A_STEP;
        int done = 0;
        for (; done < waiting.size && left > 0; done++) {
            int e = waiting.get(done);
            Unit u = world().isAlive(e) ? world().get(e, Unit.class) : null;
            if (u == null || !u.pathWanted) {
                continue;
            }
            u.pathWanted = false;
            if (!u.own && u.group == null) {
                continue;
            }
            left--;
            int i = u.index;
            float gx = u.own ? u.ownX : u.slotX;
            float gz = u.own ? u.ownZ : u.slotZ;
            u.path = u.path == null ? new NavPath() : u.path;
            u.leg = 1;
            u.pathVersion = grid.version();
            boolean found = openNear(gx, gz, x[i], z[i]) && finder.find(agent, x[i], z[i], spot.x, spot.y, u.path);
            if (!found && nearestReachable(x[i], z[i], gx, gz)) {   // as near as it gets
                finder.find(agent, x[i], z[i], spot.x, spot.y, u.path);
            }
            if (!found) {
                u.ownFailed |= u.own;
                if (!u.own) {
                    u.group.beside = true;
                    u.slotX = spot.x;
                    u.slotZ = spot.y;
                }
            }
        }
        if (done > 0) {
            waiting.removeRange(0, done - 1);
        }
    }

    /** The open cell nearest to a place, and of those as near the one nearest to where it comes from. */
    private boolean openNear(float gx, float gz, float fx, float fz) {
        int cx = grid.cellX(gx);
        int cz = grid.cellZ(gz);
        if (grid.isWalkable(cx, cz)) {
            spot.set(gx, gz);
            return true;
        }
        float best = Float.MAX_VALUE;
        for (int r = 1; r <= 8 && best == Float.MAX_VALUE; r++) {
            for (int nz = cz - r; nz <= cz + r; nz++) {
                for (int nx = cx - r; nx <= cx + r; nx++) {
                    if (Math.max(Math.abs(nx - cx), Math.abs(nz - cz)) != r || !grid.isWalkable(nx, nz)) {
                        continue;
                    }
                    float px = grid.centerX(nx);
                    float pz = grid.centerZ(nz);
                    float d = Vector2.dst2(px, pz, fx, fz);
                    if (d < best) {
                        best = d;
                        spot.set(px, pz);
                    }
                }
            }
        }
        return best < Float.MAX_VALUE;
    }

    /** The direction of its own way in {@link #way}; false while there is none yet. */
    private boolean ownWay(int i, Unit u, float gx, float gz, float delta) {
        float dx = gx - x[i];
        float dz = gz - z[i];
        u.lineAge -= delta;
        if (u.lineAge <= 0f) {
            u.lineAge = 0.25f + (i & 7) * 0.02f;
            u.lineClear = dx * dx + dz * dz < 400f && clear(x[i], z[i], gx, gz, margin(u));
        }
        if (u.lineClear) {
            way.set(dx, dz).nor();
            return true;
        }
        if (u.pathVersion != grid.version() || u.path == null || u.path.size() == 0) {
            if (!u.pathWanted) {
                u.pathWanted = true;
                waiting.add(entity[i]);
            }
            if (u.path == null || u.path.size() == 0) {
                return false;
            }
        }
        while (u.leg < u.path.size()) {
            dx = u.path.x(u.leg) - x[i];
            dz = u.path.z(u.leg) - z[i];
            float d2 = dx * dx + dz * dz;
            // it cuts a corner only where it can see the next one: else it would walk into the wall between
            boolean passed = d2 <= 0.15f * 0.15f || d2 <= 0.25f && u.leg < u.path.size() - 1
                    && clear(x[i], z[i], u.path.x(u.leg + 1), u.path.z(u.leg + 1), margin(u));
            if (!passed) {
                way.set(dx, dz).nor();
                return true;
            }
            u.leg++;
        }
        return false;
    }

    /** Whether a unit can go straight from a to b. */
    private boolean clear(float ax, float az, float bx, float bz, float margin) {
        float dx = bx - ax;
        float dz = bz - az;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        int steps = (int) (length / (grid.cellSize() * 0.4f)) + 1;
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            if (!fits(ax + dx * t, az + dz * t, margin)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------
    // Walking
    // ------------------------------------------------------------------------------------------------

    /** Where the unit wants to go in this step, and how fast. */
    private void wish(int i, Unit u, float delta) {
        wantX[i] = 0f;
        wantZ[i] = 0f;
        wantSpeed[i] = 0f;
        float full = u.speed * u.pace;
        if (!grid.isWalkable(grid.cellX(x[i]), grid.cellZ(z[i]))) {   // a building was put on it
            if (openNear(x[i], z[i], x[i], z[i])) {
                way.set(spot.x - x[i], spot.y - z[i]).nor();
                wantX[i] = way.x;
                wantZ[i] = way.y;
                wantSpeed[i] = full;
            }
            return;
        }
        if (u.own) {
            ownWish(i, u, full, delta);
            return;
        }
        Group g = u.group;
        if (g == null || g.dirty) {
            u.state = Unit.State.STANDING;
            return;
        }
        if (g.way != null && g.way.ready && !g.checked) {
            check(g);
            if (g.dirty) {
                return;
            }
        }
        float dx = u.slotX - x[i];
        float dz = u.slotZ - z[i];
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (u.arrived && d < 0.6f || d < 0.12f) {
            u.arrived = true;
            g.arrived++;
            u.state = Unit.State.STANDING;
            if (d > 0.15f) {   // pushed off its place
                wantX[i] = dx / d;
                wantZ[i] = dz / d;
                wantSpeed[i] = Math.min(full * 0.6f, d * 3f);
            }
            return;
        }
        u.arrived = false;
        float speed = g.together ? Math.min(full, g.speed) : full;
        float left = d;
        boolean going = false;
        if (g.way == null) {
            going = ownWay(i, u, u.slotX, u.slotZ, delta);
        } else {
            u.lineAge -= delta;
            if (u.lineAge <= 0f) {
                u.lineAge = 0.25f + (i & 7) * 0.02f;
                u.lineClear = d < g.reach + 12f && clear(x[i], z[i], u.slotX, u.slotZ, margin(u));
            }
            if (u.lineClear) {
                way.set(dx / d, dz / d);
                going = true;
            } else if (g.way.ready) {
                going = g.way.field.direction(x[i], z[i], way) && !way.isZero();
                left = g.way.field.distance(x[i], z[i]) + g.reach;
            } else {
                u.bestAge = 0f;
                g.quiet = 0f;
            }
        }
        if (left < u.best - 0.3f) {
            u.best = left;
            u.bestAge = 0f;
            g.quiet = 0f;
        } else {
            u.bestAge += delta;
        }
        if (d < g.reach + 4f && u.bestAge > 1.5f && g.arrived > 0) {   // no way through those who stand there
            u.slotX = x[i];
            u.slotZ = z[i];
            u.arrived = true;
            u.state = Unit.State.STANDING;
            return;
        }
        u.state = u.bestAge > 2f ? Unit.State.STUCK : Unit.State.WALKING;
        if (going) {
            wantX[i] = way.x;
            wantZ[i] = way.y;
            wantSpeed[i] = u.lineClear ? Math.min(speed, 0.3f + d * 5f) : speed;
        }
    }

    private void ownWish(int i, Unit u, float full, float delta) {
        if (u.group != null) {
            u.group.quiet = 0f;   // busy: the group waits for it
        }
        if (u.firm) {
            u.state = Unit.State.STANDING;
            return;
        }
        float dx = u.ownX - x[i];
        float dz = u.ownZ - z[i];
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        float enough = Math.max(0.12f, u.within);
        if (d <= enough || u.ownThere && d <= enough + 0.4f) {
            u.ownThere = true;
            u.ownFailed = false;
            u.state = Unit.State.STANDING;
            return;
        }
        u.ownThere = false;
        boolean going = ownWay(i, u, u.ownX, u.ownZ, delta);
        if (!going && u.path != null && u.path.size() > 0 && !u.pathWanted) {
            // At the end of its way: the place is inside something, this is as near as it gets.
            u.ownThere = !u.ownFailed;
            u.state = Unit.State.STANDING;
            return;
        }
        if (d < u.ownBest - 0.3f) {
            u.ownBest = d;
            u.ownAge = 0f;
        } else if (going) {   // to wait for a way is no reason to begin again: who is stuck asks for one
            boolean fresh = u.ownAge <= 2f;
            u.ownAge += delta;
            if (fresh && u.ownAge > 2f && u.path != null) {   // pushed off its way: a new one
                u.path.clear();
            }
            if (u.ownAge > JAM && u.slips <= 0f) {   // a crowd in a lane would stand there for ever
                u.slips = SLIP;
            }
        }
        u.state = u.ownAge > 2f ? Unit.State.STUCK : Unit.State.WALKING;
        if (u.ownAge > 12f) {
            u.ownFailed = true;
        } else if (u.ownAge > 3f && u.lineClear && d < enough + 1.5f) {
            u.ownThere = true;   // others stand in front: near enough
        }
        if (going) {
            wantX[i] = way.x;
            wantZ[i] = way.y;
            wantSpeed[i] = u.lineClear ? Math.min(full, 0.5f + (d - enough) * 6f) : full;
        }
    }

    private void steer(int i, Unit u, float delta) {
        u.slips = Math.max(0f, u.slips - delta);
        float wx = wantX[i];
        float wz = wantZ[i];
        boolean walking = wantSpeed[i] > 0f;
        float px = 0f;
        float pz = 0f;
        float shiftX = 0f;
        float shiftZ = 0f;
        float slow = 1f;
        boolean firm = u.firm || held(i, u);
        int bx = MathUtils.clamp((int) ((x[i] - grid.originX()) / BUCKET), 0, across - 1);
        int bz = MathUtils.clamp((int) ((z[i] - grid.originZ()) / BUCKET), 0, down - 1);
        for (int cz = Math.max(0, bz - 1); cz <= Math.min(down - 1, bz + 1); cz++) {
            for (int cx = Math.max(0, bx - 1); cx <= Math.min(across - 1, bx + 1); cx++) {
                for (int o = head[cz * across + cx]; o >= 0; o = next[o]) {
                    if (o == i || unit[o].aside || unit[o].slips > 0f || u.slips > 0f) {
                        continue;
                    }
                    float dx = x[i] - x[o];
                    float dz = z[i] - z[o];
                    float d2 = dx * dx + dz * dz;
                    if (d2 > 4f) {
                        continue;
                    }
                    Unit other = unit[o];
                    float body = u.radius + other.radius;
                    float d = (float) Math.sqrt(d2);
                    if (d < 1e-3f) {   // on one spot: apart by their numbers
                        dx = i < o ? 1f : -1f;
                        dz = 0f;
                    } else {
                        dx /= d;
                        dz /= d;
                    }
                    boolean otherWalks = wantSpeed[o] > 0f;
                    float ahead = -(dx * wx + dz * wz);   // 1: the other is straight ahead
                    boolean against = walking && otherWalks && wx * wantX[o] + wz * wantZ[o] < -0.2f;
                    if (walking && ahead > 0.3f && (against || !otherWalks) && d < body + 1.2f) {
                        // round it: those who come keep to the right, those who stand are passed on the nearer side
                        float side = against ? 1f : wx * dz - wz * dx > 0f ? 1f : -1f;
                        float s = (1f - Math.max(0f, d - body) / 1.2f) * (against ? 1f : 0.9f);
                        px += -wz * s * side;
                        pz += wx * s * side;
                    }
                    if (walking && otherWalks && !against && ahead > 0.6f) {   // behind one who goes the same way
                        slow = Math.min(slow, Math.max(0.15f, (d - body * 0.9f) / (body * 0.3f)));
                    }
                    float room = body * 1.35f;
                    if (d < room && !firm) {
                        float s = (1f - d / room) * (walking ? 1.1f : otherWalks ? 1.6f : 0.5f);
                        if (!walking && otherWalks) {   // aside, not along in front of who comes
                            float along = dx * wantX[o] + dz * wantZ[o];
                            float ox = dx - along * wantX[o];
                            float oz = dz - along * wantZ[o];
                            float l = (float) Math.sqrt(ox * ox + oz * oz);
                            if (l < 0.05f) {
                                ox = -wantZ[o];
                                oz = wantX[o];
                                l = 1f;
                            }
                            px += ox / l * s;
                            pz += oz / l * s;
                        } else {
                            px += dx * s;
                            pz += dz * s;
                        }
                    }
                    if (d < body && !firm) {
                        // those who meet may squeeze past each other for a moment
                        float close = against ? body * 0.72f : body;
                        if (d < close) {
                            float s = (close - d) * (other.firm ? 0.8f : 0.5f);
                            shiftX += dx * s;
                            shiftZ += dz * s;
                        }
                    }
                }
            }
        }
        float full = u.speed * u.pace;
        float vx;
        float vz;
        if (walking) {
            wx += px;
            wz += pz;
            float l = (float) Math.sqrt(wx * wx + wz * wz);
            float k = l > 1e-3f ? wantSpeed[i] * slow * Math.min(1f, l) / l : 0f;
            vx = wx * k;
            vz = wz * k;
        } else {
            float l = (float) Math.sqrt(px * px + pz * pz);
            float k = l > 0.12f ? Math.min(1f, l) * 0.6f * full / l : 0f;   // makes way
            vx = px * k;
            vz = pz * k;
        }
        float ease = 1f - (float) Math.exp(-12f * delta);
        u.velocityX += (vx - u.velocityX) * ease;
        u.velocityZ += (vz - u.velocityZ) * ease;
        float most = 0.12f;
        shiftX = MathUtils.clamp(shiftX, -most, most);
        shiftZ = MathUtils.clamp(shiftZ, -most, most);
        move(i, u, u.velocityX * delta + shiftX, u.velocityZ * delta + shiftZ);
    }

    private boolean held(int i, Unit u) {
        if (u.own || u.group != null) {
            return false;
        }
        OrderQueue q = world().get(entity[i], OrderQueue.class);
        return q != null && q.is(Order.HOLD);
    }

    private float margin(Unit u) {
        return Math.min(u.radius, grid.cellSize() * 0.3f);
    }

    private boolean fits(float px, float pz, float m) {
        return grid.isWalkable(grid.cellX(px - m), grid.cellZ(pz - m))
                && grid.isWalkable(grid.cellX(px + m), grid.cellZ(pz - m))
                && grid.isWalkable(grid.cellX(px - m), grid.cellZ(pz + m))
                && grid.isWalkable(grid.cellX(px + m), grid.cellZ(pz + m));
    }

    private void move(int i, Unit u, float dx, float dz) {
        float m = margin(u);
        if (!fits(x[i], z[i], m)) {   // inside something: out of it, whatever is in the way
            if (openNear(x[i], z[i], x[i], z[i]) && !grid.isWalkable(grid.cellX(x[i]), grid.cellZ(z[i]))) {
                x[i] += dx;
                z[i] += dz;
            } else {   // over the edge of its cell
                float cx = grid.centerX(grid.cellX(x[i]));
                float cz = grid.centerZ(grid.cellZ(z[i]));
                x[i] += MathUtils.clamp(cx - x[i], -0.04f, 0.04f);
                z[i] += MathUtils.clamp(cz - z[i], -0.04f, 0.04f);
            }
            return;
        }
        if (fits(x[i] + dx, z[i], m)) {
            x[i] += dx;
        } else {   // caught on a corner: towards the middle of its cell
            float ahead = x[i] + Math.signum(dx) * (m + Math.abs(dx));
            if (grid.isWalkable(grid.cellX(ahead), grid.cellZ(z[i]))) {
                dz += Math.signum(grid.centerZ(grid.cellZ(z[i])) - z[i]) * 0.02f;
            }
            u.velocityX = 0f;
        }
        if (fits(x[i], z[i] + dz, m)) {
            z[i] += dz;
        } else {
            float side = Math.signum(grid.centerX(grid.cellX(x[i])) - x[i]) * 0.02f;
            float ahead = z[i] + Math.signum(dz) * (m + Math.abs(dz));
            boolean corner = grid.isWalkable(grid.cellX(x[i]), grid.cellZ(ahead));
            x[i] += corner && fits(x[i] + side, z[i], m) ? side : 0f;
            u.velocityZ = 0f;
        }
    }

    private void write(int i, Unit u, float delta) {
        Transform t = world().get(entity[i], Transform.class);
        t.position.x = x[i];
        t.position.z = z[i];
        if (ground != null) {
            float height = ground.heightAt(x[i], z[i]);
            if (!Float.isNaN(height)) {
                t.position.y = height;
            }
        }
        float target = Float.NaN;
        boolean walks = wantSpeed[i] > 0f && !u.arrived;
        if (walks && u.velocityX * u.velocityX + u.velocityZ * u.velocityZ > 0.2f) {
            target = MathUtils.atan2(u.velocityX, u.velocityZ) * MathUtils.radiansToDegrees;
        } else if (!walks && !Float.isNaN(u.faceYaw)) {
            target = u.faceYaw;
        }
        if (!Float.isNaN(target)) {
            float turn = wrap(target - u.yaw);
            if (turn != 0f) {
                float most = u.turnRate * delta;
                u.yaw = wrap(u.yaw + MathUtils.clamp(turn, -most, most));
                t.setRotation(u.yaw, 0f, 0f);
            }
        }
    }

    private int bucket(float px, float pz) {
        int bx = MathUtils.clamp((int) ((px - grid.originX()) / BUCKET), 0, across - 1);
        int bz = MathUtils.clamp((int) ((pz - grid.originZ()) / BUCKET), 0, down - 1);
        return bz * across + bx;
    }

    static float wrap(float degrees) {
        float turned = degrees % 360f;
        return turned > 180f ? turned - 360f : turned <= -180f ? turned + 360f : turned;
    }
}
