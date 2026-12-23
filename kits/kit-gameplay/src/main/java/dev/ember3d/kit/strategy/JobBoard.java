package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.save.SaveData;
import java.util.Objects;

/**
 * All there is to do for one team (F3-149). It looks round once in half a second and puts up jobs for building sites,
 * for {@link Workplace}s and what they need and make, for {@link Heap}s, and for the {@link ResourceNode}s the player
 * has {@linkplain #mark marked}. A {@link ColonistSystem} has them done. A job is reserved by one, and free again when
 * they leave it, die or go.
 */
@PublicApi
public final class JobBoard extends EntitySystem {

    /** Steps between two looks round. */
    static final int LOOK = 30;
    /** So many build one site. */
    private static final int BUILDERS = 3;
    /** A place where nobody could go is left alone for so many seconds. */
    private static final float REST = 10f;

    private final EventBus events;
    private final int team;
    private final Buildings buildings;
    private final Stock stock;
    private final WorkTypes types;
    private final Family sites;
    private final Family heaps;
    private final Family nodes;
    private final Array<Job> jobs = new Array<>();
    private final ObjectIntMap<String> priorities = new ObjectIntMap<>();
    private final Array<EntityRef> marked = new Array<>();
    private final Vector3 at = new Vector3();
    private int step;
    private int last;

    public JobBoard(World world, EventBus events, int team, Buildings buildings, Stocks stocks, WorkTypes types) {
        super(Phase.FIXED, world.family(Workplace.class, Transform.class));
        this.events = Objects.requireNonNull(events, "events");
        this.team = team;
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.stock = stocks.of(team);
        this.types = Objects.requireNonNull(types, "types");
        sites = world.family(Building.class, Construction.class);
        heaps = world.family(Heap.class, Transform.class);
        nodes = world.family(ResourceNode.class, Transform.class);
    }

    // ------------------------------------------------------------------------------------------------
    // For the game
    // ------------------------------------------------------------------------------------------------

    /**
     * Puts up a job of the game's own: somebody goes to the place and works there; then comes {@link JobDone}.
     *
     * @param urgency 0 to 1; the board's own jobs have about 0.5
     * @param seconds how long it takes
     * @return its number
     */
    public int post(String kind, int place, float urgency, float seconds) {
        Job job = add(kind, Job.Role.POSTED, world().ref(place), urgency);
        job.seconds = seconds;
        return job.number;
    }

    /** Takes a job down, also when somebody is at it. */
    public void withdraw(int number) {
        for (int i = 0; i < jobs.size; i++) {
            if (jobs.get(i).number == number) {
                jobs.get(i).over = true;
                jobs.removeIndex(i);
                return;
            }
        }
    }

    /** How much a kind of work matters: 0 is never, 5 first of all; 3 at start. */
    public void setPriority(String kind, int priority) {
        if (priority < 0 || priority > 5) {
            throw new IllegalArgumentException("priority must be 0 to 5 (was " + priority + ")");
        }
        priorities.put(kind, priority);
    }

    public int priority(String kind) {
        return priorities.get(kind, 3);
    }

    /** How many jobs of a kind wait for somebody. */
    public int open(String kind) {
        int n = 0;
        for (int i = 0; i < jobs.size; i++) {
            n += jobs.get(i).taker == null && jobs.get(i).kind.equals(kind) ? 1 : 0;
        }
        return n;
    }

    /** How many jobs of a kind somebody is at. */
    public int taken(String kind) {
        int n = 0;
        for (int i = 0; i < jobs.size; i++) {
            n += jobs.get(i).taker != null && jobs.get(i).kind.equals(kind) ? 1 : 0;
        }
        return n;
    }

    /** All jobs, taken or not; for the screen, do not change it. */
    public Array<Job> jobs() {
        return jobs;
    }

    /** Has a node gathered, until it is empty or {@link #unmark}ed. */
    public void mark(int node) {
        if (world().has(node, ResourceNode.class) && !isMarked(node)) {
            marked.add(world().ref(node));
        }
    }

    public void unmark(int node) {
        for (int i = marked.size - 1; i >= 0; i--) {
            if (marked.get(i).entity(world()) == node) {
                marked.removeIndex(i);
            }
        }
    }

    public boolean isMarked(int node) {
        for (int i = 0; i < marked.size; i++) {
            if (marked.get(i).entity(world()) == node) {
                return true;
            }
        }
        return false;
    }

    /** Puts goods on the ground; somebody will bring them to a store. */
    public int drop(String kind, int amount, float x, float y, float z) {
        int e = world().create();
        world().add(e, new Transform()).teleport(x, y, z);
        Heap heap = world().add(e, new Heap());
        heap.kind = kind;
        heap.amount = amount;
        events.publish(new HeapDropped(e, kind, amount));
        return e;
    }

    /** Writes the goods that lie at a workplace; those that somebody works with now count as not used yet. */
    public void save(int workplace, SaveData into) {
        Workplace w = world().get(workplace, Workplace.class);
        Recipe r = types.recipe(w.recipe);
        for (String good : types.resources()) {
            int in = w.has(good) + at(Job.Role.MAKE, workplace, null) * r.in().of(good);
            if (in > 0) {
                into.child("in").set(good, in);
            }
            if (w.made(good) > 0) {
                into.child("out").set(good, w.made(good));
            }
        }
    }

    /** Puts there what {@link #save} wrote. */
    public void load(int workplace, SaveData from) {
        Workplace w = world().get(workplace, Workplace.class);
        for (String good : types.resources()) {
            w.in.put(good, Math.max(0, from.child("in").getInt(good, 0)));
            w.out.put(good, Math.max(0, from.child("out").getInt(good, 0)));
        }
    }

    Stock stock() {
        return stock;
    }

    WorkTypes types() {
        return types;
    }

    int team() {
        return team;
    }

    // ------------------------------------------------------------------------------------------------
    // Putting jobs up
    // ------------------------------------------------------------------------------------------------

    private Job add(String kind, Job.Role role, EntityRef place, float urgency) {
        Job job = new Job(kind, role, place, ++last, urgency);
        jobs.add(job);
        return job;
    }

    /** Makes the number of free jobs right; those taken are left alone. */
    private void want(String kind, Job.Role role, int place, String good, int free, float urgency) {
        for (int i = jobs.size - 1; i >= 0; i--) {
            Job job = jobs.get(i);
            if (job.taker == null && job.role == role && job.place.entity(world()) == place && job.good.equals(good)) {
                if (free > 0) {
                    free--;
                    job.urgency = urgency;
                } else {
                    job.over = true;
                    jobs.removeIndex(i);
                }
            }
        }
        for (; free > 0; free--) {
            add(kind, role, world().ref(place), urgency).good = good;
        }
    }

    private int at(Job.Role role, int place, String good) {
        int n = 0;
        for (int i = 0; i < jobs.size; i++) {
            Job job = jobs.get(i);
            n += job.taker != null && job.role == role && job.place.entity(world()) == place
                    && (good == null || job.good.equals(good)) ? 1 : 0;
        }
        return n;
    }

    @Override
    protected void begin() {
        step++;
        for (int i = jobs.size - 1; i >= 0; i--) {
            Job job = jobs.get(i);
            job.rest -= 1f / 60f;
            if (job.taker != null && gone(job.taker)) {   // before the place: what was spoken for is free again
                free(job, false);
            }
            if (!job.place.isAlive(world())) {
                job.over = true;
                jobs.removeIndex(i);
            }
        }
        if (step % LOOK == 1) {
            lookRound();
        }
    }

    private boolean gone(EntityRef ref) {
        int e = ref.entity(world());
        Health h = e == World.NONE ? null : world().get(e, Health.class);
        return e == World.NONE || h != null && h.dead;
    }

    private boolean mine(int e) {
        Team t = world().get(e, Team.class);
        return (t == null ? team : t.id) == team;
    }

    private void lookRound() {
        IntArray all = sites.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (world().isAlive(e) && mine(e) && !buildings.finished(e)) {
                want(Job.BUILD, Job.Role.SITE, e, "", BUILDERS - at(Job.Role.SITE, e, null), 0.5f);
            }
        }
        for (int i = jobs.size - 1; i >= 0; i--) {   // finished meanwhile
            Job job = jobs.get(i);
            if (job.role == Job.Role.SITE && job.taker == null && buildings.finished(job.place.entity(world()))) {
                job.over = true;
                jobs.removeIndex(i);
            }
        }
        all = heaps.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Heap heap = world().get(e, Heap.class);
            boolean wanted = heap.amount > 0 && room(heap.kind) && at(Job.Role.HEAP, e, null) == 0;
            want(Job.CARRY, Job.Role.HEAP, e, heap.kind, wanted ? 1 : 0, 0.5f);
        }
        for (int i = marked.size - 1; i >= 0; i--) {
            int e = marked.get(i).entity(world());
            ResourceNode node = e == World.NONE ? null : world().get(e, ResourceNode.class);
            if (node == null || node.left <= 0) {
                marked.removeIndex(i);
                continue;
            }
            int busy = at(Job.Role.NODE, e, null);
            want(Job.GATHER, Job.Role.NODE, e, node.kind,
                    room(node.kind) ? Math.max(0, Math.min(node.places, node.left) - busy) : 0, 0.3f);
        }
        all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            if (!isMarked(all.get(i))) {
                want(Job.GATHER, Job.Role.NODE, all.get(i), world().get(all.get(i), ResourceNode.class).kind, 0, 0f);
            }
        }
    }

    private boolean room(String good) {
        return stock.limit(good) > stock.get(good);
    }

    @Override
    protected void process(int e, float delta) {
        if (step % LOOK != 1 || !mine(e) || world().has(e, Building.class) && !buildings.finished(e)) {
            return;
        }
        Workplace w = world().get(e, Workplace.class);
        Recipe r = types.recipe(w.recipe);
        boolean enough = w.closed || w.until > 0 && r.out().size() > 0
                && stock.get(r.out().kind(0)) + w.made(r.out().kind(0)) >= w.until;
        int busy = at(Job.Role.MAKE, e, null);
        int rounds = Integer.MAX_VALUE;   // that there are goods for
        for (int i = 0; i < r.in().size(); i++) {
            String good = r.in().kind(i);
            rounds = Math.min(rounds, w.has(good) / r.in().amount(i));
            int lacking = r.in().amount(i) * w.places * 2 - w.has(good) - w.coming.get(good, 0);
            want(Job.CARRY, Job.Role.BRING, e, good,
                    !enough && lacking > 0 && stock.get(good) > 0 ? 1 : 0, 0.7f);
        }
        boolean full = false;
        for (int i = 0; i < r.out().size(); i++) {
            String good = r.out().kind(i);
            int waiting = w.made(good) - w.going.get(good, 0);
            full |= w.made(good) >= r.out().amount(i) * 8;   // no room for more: somebody must fetch it
            want(Job.CARRY, Job.Role.FETCH, e, good, waiting > 0 && room(good) ? 1 : 0,
                    Math.min(0.9f, 0.45f + 0.05f * waiting / r.out().amount(i)));
        }
        int free = enough || full ? 0 : Math.min(w.places - busy, rounds);
        want(r.kind(), Job.Role.MAKE, e, "", free,
                feeds(r) && hungry() ? 0.8f : 0.4f);
        w.empty = free > 0 && busy == 0 ? w.empty + LOOK / 60f : 0f;
    }

    /** Places where something is wrong. */
    void notices(ColonistSystem out) {
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Workplace w = world().get(e, Workplace.class);
            if (!mine(e)) {
                continue;
            }
            world().transforms().getWorldPosition(e, at);
            if (w.empty > 30f) {
                out.notice(Notice.Kind.NO_WORKERS, e, at);
            }
            Recipe r = types.recipe(w.recipe);
            for (int o = 0; o < r.out().size(); o++) {
                if (w.made(r.out().kind(o)) > 0 && !room(r.out().kind(o))) {
                    out.notice(Notice.Kind.STORE_FULL, e, at);
                    break;
                }
            }
        }
    }

    private boolean feeds(Recipe r) {
        for (int i = 0; i < r.out().size(); i++) {
            if (types.food(r.out().kind(i)) > 0f) {
                return true;
            }
        }
        return false;
    }

    private boolean hungry() {
        return foodLeft() < 4f;
    }

    /** How many empty stomachs the stores would fill. */
    float foodLeft() {
        float sum = 0f;
        for (int i = 0; i < types.resources().size(); i++) {
            String good = types.resources().get(i);
            sum += types.food(good) * stock.get(good);
        }
        return sum;
    }

    // ------------------------------------------------------------------------------------------------
    // Taking them
    // ------------------------------------------------------------------------------------------------

    /** Reserves the best job for a colonist; null if there is none. */
    Job take(int colonist, Colonist c, float x, float z) {
        Job best = null;
        float most = -Float.MAX_VALUE;
        for (int i = 0; i < jobs.size; i++) {
            Job job = jobs.get(i);
            int priority = priority(job.kind);
            if (job.taker != null || job.rest > 0f || priority == 0) {
                continue;
            }
            world().transforms().getWorldPosition(job.place.entity(world()), at);
            float far = (float) Math.sqrt((at.x - x) * (at.x - x) + (at.z - z) * (at.z - z));
            float score = priority * 1000f + job.urgency * 60f + (c.skill(job.kind) - 1f) * 20f - far;
            if (score > most && can(job)) {
                most = score;
                best = job;
            }
        }
        if (best != null) {
            best.taker = world().ref(colonist);
            reserve(best, c.most);
        }
        return best;
    }

    /** What it needs may be gone since it was put up. */
    private boolean can(Job job) {
        int e = job.place.entity(world());
        return switch (job.role) {
            case MAKE -> {
                Recipe r = types.recipe(world().get(e, Workplace.class).recipe);
                boolean all = true;
                for (int i = 0; i < r.in().size(); i++) {
                    all &= world().get(e, Workplace.class).has(r.in().kind(i)) >= r.in().amount(i);
                }
                yield all;
            }
            case BRING -> stock.get(job.good) > 0;
            case FETCH -> {
                Workplace w = world().get(e, Workplace.class);
                yield w.made(job.good) > w.going.get(job.good, 0);
            }
            case SITE -> !buildings.finished(e);
            case NODE -> world().get(e, ResourceNode.class).left > 0;
            default -> true;
        };
    }

    private void reserve(Job job, int most) {
        int e = job.place.entity(world());
        if (job.role == Job.Role.MAKE) {
            Workplace w = world().get(e, Workplace.class);
            Recipe r = types.recipe(w.recipe);
            for (int i = 0; i < r.in().size(); i++) {
                w.in.getAndIncrement(r.in().kind(i), 0, -r.in().amount(i));
            }
            job.seconds = r.seconds();
        } else if (job.role == Job.Role.BRING) {
            Workplace w = world().get(e, Workplace.class);
            Recipe r = types.recipe(w.recipe);
            job.amount = Math.max(1, Math.min(most,
                    r.in().of(job.good) * w.places * 2 - w.has(job.good) - w.coming.get(job.good, 0)));
            w.coming.getAndIncrement(job.good, 0, job.amount);
        } else if (job.role == Job.Role.FETCH) {
            Workplace w = world().get(e, Workplace.class);
            job.amount = Math.min(most, w.made(job.good) - w.going.get(job.good, 0));
            w.going.getAndIncrement(job.good, 0, job.amount);
        }
    }

    /** Undoes what was spoken for. */
    private void unreserve(Job job) {
        int e = job.place.entity(world());
        Workplace w = e == World.NONE ? null : world().get(e, Workplace.class);
        if (w == null) {
            return;
        }
        if (job.role == Job.Role.BRING) {
            w.coming.getAndIncrement(job.good, 0, -job.amount);
        } else if (job.role == Job.Role.FETCH) {
            w.going.getAndIncrement(job.good, 0, -job.amount);
        } else if (job.role == Job.Role.MAKE) {
            Recipe r = types.recipe(w.recipe);
            for (int i = 0; i < r.in().size(); i++) {
                w.in.getAndIncrement(r.in().kind(i), 0, r.in().amount(i));
            }
        }
        job.amount = 0;
    }

    /** Nobody does it any more. @param blocked whether nobody can get there: it is left alone for a while */
    void free(Job job, boolean blocked) {
        if (job.taker == null) {
            return;
        }
        unreserve(job);
        job.taker = null;
        job.rest = blocked ? REST : 0f;
    }

    /** The goods of a carrying job are in hand: what was spoken for at the workplace is taken. */
    int pickUp(Job job) {
        int e = job.place.entity(world());
        if (job.role == Job.Role.FETCH) {
            Workplace w = world().get(e, Workplace.class);
            w.going.getAndIncrement(job.good, 0, -job.amount);
            w.out.getAndIncrement(job.good, 0, -job.amount);
            int taken = job.amount;
            job.amount = 0;
            return taken;
        }
        return 0;
    }

    /** It is done and off the board. */
    void done(Job job, int colonist) {
        int e = job.place.entity(world());
        if (job.role == Job.Role.MAKE && e != World.NONE) {
            Workplace w = world().get(e, Workplace.class);
            Recipe r = types.recipe(w.recipe);
            for (int i = 0; i < r.out().size(); i++) {
                w.out.getAndIncrement(r.out().kind(i), 0, r.out().amount(i));
            }
        }
        job.over = true;
        jobs.removeValue(job, true);
        events.publish(new JobDone(job.number, job.kind, e, colonist));
    }
}
