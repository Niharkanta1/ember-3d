package dev.ember3d.games.shooter;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Spawned;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.RoomFightAborted;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.RoomUnloading;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.render.Outline;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;

/**
 * GD3-001's boss (F3-049): takes over the fight of sector (0, 0)'s boss room and runs the Warden's three phases as two
 * {@code kit.ai} states, {@code warden} (the phase's movement and fire pattern) and {@code warden shield} (between
 * phases). Create it before {@link Rooms}: both listen to {@link RoomLoaded}, and the room's spawners must be changed
 * before {@code Rooms} collects the fight.
 */
final class Warden {

    static final String PREFAB = "prefab.warden";
    static final float SHIELD_SECONDS = 1f;
    static final int RING = 12;
    static final float RING_TURN = 15f;
    static final float RING_SPEED = 4.5f;
    static final float RING_SECONDS = 2f;
    static final int SPIRAL_ARMS = 3;
    static final float SPIRAL_TURN = 11f;
    static final float SPIRAL_SPEED = 5.5f;
    static final float SPIRAL_RATE = 6f;
    static final int CALLS = 2;
    static final float CALL_SECONDS = 8f;
    static final int MOST_CHASERS = 4;
    static final int BURST = 5;
    static final float BURST_SPEED = 9f;
    /** Phase 3: seconds from a ring to the aimed burst, and from the burst to the next ring. */
    static final float MIX_SECONDS = 1.1f;
    /** Walking speeds by phase, m/s. */
    static final float[] SPEED = {2.2f, 3f, 3.4f};
    /** Seconds before the first shot of a phase. */
    static final float FIRST_SHOT = 0.5f;

    /** Room-local metres (the room is 2 x 2 cells): where it appears and its stand. */
    static final float[] ENTRANCE = {6f, 13.5f};
    static final float[] STAND = {6f, 11f};
    /**
     * The room's cover, room-local: x, z, and how far from its centre the Warden's centre must pass (its corner's
     * distance plus the Warden's radius). It walks around what is in its way, {@link #AROUND} further out.
     */
    static final float[][] COVER = {{6f, 6f, 2.6f}, {2f, 2f, 1.95f}, {10f, 2f, 1.95f}, {2f, 10f, 1.95f},
        {10f, 10f, 1.95f}};
    private static final float AROUND = 0.4f;

    private static final Log LOG = Log.get("shooter");

    private final World world;
    private final EventBus events;
    private final PrefabLibrary prefabs;
    private final HealthSystem health;
    private final EnemyStates states;
    private final float cell;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final IntArray chasers = new IntArray();
    private final Vector3 entrance = new Vector3();
    private final Vector3 stand = new Vector3();
    private final Vector3 middle = new Vector3();
    private final Vector3[] cover = new Vector3[COVER.length];
    private final Vector3 at = new Vector3();
    private final Vector3 goal = new Vector3();
    private final Color outline = new Color();

    private SectorLayout layout;
    private int room = -1;
    private int spawner = World.NONE;
    private int warden = World.NONE;
    private int player = World.NONE;
    private int phase = 1;
    private int startPhase = 1;
    private float callIn;
    private float mixIn;
    private boolean ringNext;
    private int volleys;
    private int callsDue;
    private boolean calling;
    private boolean placed;

    Warden(World world, EventBus events, PrefabLibrary prefabs, HealthSystem health, EnemyStates states, float cell) {
        this.world = world;
        this.events = events;
        this.prefabs = prefabs;
        this.health = health;
        this.states = states;
        this.cell = cell;
        subscriptions.add(events.on(RoomLoaded.class, this::loaded));
        subscriptions.add(events.on(RoomUnloading.class, e -> {
            if (e.layout() == layout && e.room() == room) {
                gone();
                layout = null;
                room = -1;
                spawner = World.NONE;
            }
        }));
        subscriptions.add(events.on(RoomFightAborted.class, e -> {
            if (e.layout() == layout && e.room() == room) {
                gone();   // Rooms destroyed it and its chasers
            }
        }));
        subscriptions.add(events.on(Spawned.class, this::spawned));
        subscriptions.add(events.on(Damaged.class, this::damaged));
        subscriptions.add(events.on(Died.class, this::died));
    }

    /** Whom it hunts. */
    void target(int player) {
        this.player = player;
    }

    /** Dev option: it appears with the health just above {@code phase}'s threshold, so one hit starts that phase. */
    void startAt(int phase) {
        startPhase = MathUtils.clamp(phase, 1, 3);
    }

    /** The middle of the cell inside the boss room's door. */
    static Vector3 doorway(SectorLayout layout, float cell, Vector3 out) {
        for (int r = 0; r < layout.roomCount(); r++) {
            SectorLayout.Room room = layout.room(r);
            if (room.role().equals("boss")) {
                Matrix4 m = new Matrix4();
                RoomGrid.placement(layout.worldCellX(room), layout.worldCellZ(room), room.turns(), cell, m);
                return out.setZero().mul(m);
            }
        }
        return out;
    }

    void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
    }

    /** Registers the Warden's two states. */
    void register(BrainSystem brains) {
        brains.state("warden", new AiState() {
            @Override
            public void enter(int e, World w) {
                begin(e);
            }

            @Override
            public String update(int e, World w, float dt) {
                fight(e, dt);
                return null;
            }

            @Override
            public void exit(int e, World w) {
                still(e);
            }
        });
        brains.state("warden shield", new AiState() {
            @Override
            public void enter(int e, World w) {
                still(e);
                Outline o = w.get(e, Outline.class);
                outline.set(o.color);
                o.color.set(Color.WHITE);
            }

            @Override
            public String update(int e, World w, float dt) {
                return w.get(e, Brain.class).stateTime >= SHIELD_SECONDS - 1e-4f ? "warden" : null;
            }

            @Override
            public void exit(int e, World w) {
                w.get(e, Outline.class).color.set(outline);
                w.get(e, Health.class).damageMultiplier = 1;
            }
        });
    }

    boolean alive() {
        return warden != World.NONE;
    }

    /** The Warden, or {@code World.NONE} when it is not in a fight. */
    int entity() {
        return warden;
    }

    /** Its health, 0 to 1; 0 without a Warden. */
    float health() {
        if (!alive()) {
            return 0f;
        }
        Health h = world.get(warden, Health.class);
        return h.current < 0 ? 1f : (float) h.current / h.max;
    }

    /** The middle of its room. */
    Vector3 middle(Vector3 out) {
        return out.set(middle);
    }

    int phase() {
        return phase;
    }

    boolean shielded() {
        return alive() && world.get(warden, Health.class).damageMultiplier == 0;
    }

    /** The chasers it called that still live. */
    int livingChasers() {
        int n = 0;
        for (int i = chasers.size - 1; i >= 0; i--) {
            int c = chasers.get(i);
            if (!world.isAlive(c)) {
                chasers.removeIndex(i);
            } else if (!world.get(c, Health.class).dead) {
                n++;
            }
        }
        return n;
    }

    /** Phase 1 above two thirds of the health, 2 above one third, then 3. */
    static int phaseOf(int current, int max) {
        return current * 3 > max * 2 ? 1 : current * 3 > max ? 2 : 3;
    }

    /** Once a frame, outside the systems: puts a new Warden at its entrance and spawns the chasers it called. */
    void update() {
        if (alive() && !placed) {
            placed = true;
            world.get(warden, Transform.class).teleport(entrance.x, 0f, entrance.z);
            if (startPhase > 1) {
                Health h = world.get(warden, Health.class);
                h.current = h.max * (4 - startPhase) / 3 + 1;
            }
        }
        while (callsDue > 0 && alive()) {
            float side = callsDue % 2 == 0 ? 2.5f : -2.5f;
            callsDue--;
            if (livingChasers() >= MOST_CHASERS) {
                continue;
            }
            world.transforms().getWorldPosition(warden, at);
            int c = prefabs.spawn(world, "prefab.chaser", at.x + side, 0f, at.z);
            chasers.add(c);
            calling = true;
            events.publish(new Spawned(spawner, c));   // the room counts it in the fight
            calling = false;
        }
    }

    // ---- events ----

    private void loaded(RoomLoaded e) {
        SectorLayout l = e.layout();
        SectorLayout.Room r = l.room(e.room());
        if (l.sectorX() != 0 || l.sectorZ() != 0 || !r.role().equals("boss")) {
            return;
        }
        int mine = World.NONE;
        for (int i = 0; i < e.entities().size; i++) {
            int entity = e.entities().get(i);
            Spawner s = world.isAlive(entity) ? world.get(entity, Spawner.class) : null;
            if (s == null || !Rooms.FIGHT.equals(s.waitFor)) {
                continue;
            }
            if (mine == World.NONE) {
                mine = entity;
                s.prefab = PREFAB;
                s.total = 1;
                s.burst = 1;
                s.maxAlive = 1;
                s.delay = 0.6f;
            } else {
                s.waitFor = "warden.off";   // no such zone: it never starts, and Rooms leaves it out of the fight
            }
        }
        if (mine == World.NONE) {
            LOG.warn("The boss room " + l.roomKey(e.room()) + " has no fight spawner: no Warden");
            return;
        }
        layout = l;
        room = e.room();
        spawner = mine;
        Matrix4 placement = new Matrix4();
        RoomGrid.placement(l.worldCellX(r), l.worldCellZ(r), r.turns(), cell, placement);
        entrance.set(ENTRANCE[0], 0f, ENTRANCE[1]).mul(placement);
        stand.set(STAND[0], 0f, STAND[1]).mul(placement);
        middle.set(COVER[0][0], 0f, COVER[0][1]).mul(placement);
        for (int i = 0; i < cover.length; i++) {
            cover[i] = new Vector3(COVER[i][0], 0f, COVER[i][1]).mul(placement);
        }
    }

    private void spawned(Spawned e) {
        if (calling || spawner == World.NONE || e.spawner() != spawner) {
            return;
        }
        warden = e.entity();
        phase = 1;
        volleys = 0;
        callsDue = 0;
        chasers.clear();
        placed = false;   // its components are queued while the spawner system runs: update() places it
    }

    private void damaged(Damaged e) {
        if (e.target() != warden || !alive()) {
            return;
        }
        int now = phaseOf(e.healthLeft(), world.get(warden, Health.class).max);
        if (e.healthLeft() > 0 && now > phase) {
            phase = now;
            world.get(warden, Health.class).damageMultiplier = 0;   // from this hit on, not from the next step
            world.get(warden, Brain.class).change("warden shield");
            events.publish(new WardenPhase(warden, phase));
        }
    }

    private void died(Died e) {
        if (e.entity() != warden || !alive()) {
            return;
        }
        int by = warden;
        warden = World.NONE;
        callsDue = 0;
        for (int i = 0; i < chasers.size; i++) {
            if (world.isAlive(chasers.get(i))) {
                health.kill(chasers.get(i), by);
            }
        }
        chasers.clear();
        events.publish(new BossDefeated(by, layout, room));
    }

    private void gone() {
        warden = World.NONE;
        callsDue = 0;
        chasers.clear();
    }

    // ---- the phases ----

    private void begin(int e) {
        world.get(e, CharacterMotor.class).speed = SPEED[phase - 1];
        Weapon w = world.get(e, Weapon.class);
        w.cooldownLeft = FIRST_SHOT;
        switch (phase) {
            case 1 -> ring(w);
            case 2 -> {
                pattern(w, SPIRAL_ARMS, 360f, 1, SPIRAL_SPEED, SPIRAL_RATE);
                callIn = FIRST_SHOT;
            }
            default -> {
                mixIn = FIRST_SHOT;
                ringNext = true;
            }
        }
        volleys = w.shots;
    }

    private static void ring(Weapon w) {
        pattern(w, RING, 360f, 1, RING_SPEED, 1f / RING_SECONDS);
    }

    private static void pattern(Weapon w, int count, float arc, int burst, float speed, float rate) {
        w.count = count;
        w.arc = arc;
        w.burst = burst;
        w.speed = speed;
        w.rate = rate;
    }

    private void still(int e) {
        Intent in = world.get(e, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.firing = false;
    }

    private void fight(int e, float dt) {
        Health prey = world.isAlive(player) ? world.get(player, Health.class) : null;
        if (prey == null || prey.dead) {
            still(e);
            return;
        }
        world.transforms().getWorldPosition(e, at);
        world.transforms().getWorldPosition(player, goal);
        Intent in = world.get(e, Intent.class);
        Weapon w = world.get(e, Weapon.class);
        float toX = goal.x - at.x;
        float toZ = goal.z - at.z;
        in.faceX = toX;
        in.faceZ = toZ;
        switch (phase) {
            case 1 -> {
                turnAim(in, (w.shots - volleys) * RING_TURN);
                in.firing = true;
            }
            case 2 -> {
                turnAim(in, (w.shots - volleys) * SPIRAL_TURN);
                in.firing = true;
                callIn -= dt;
                if (callIn <= 0f) {
                    callIn += CALL_SECONDS;
                    callsDue = CALLS;
                }
                goal.set(stand);
            }
            default -> {
                in.aimX = toX;
                in.aimZ = toZ;
                in.firing = false;
                mixIn -= dt;
                if (mixIn <= 0f) {   // one volley: the weapon fires this step, and a burst goes on by itself
                    mixIn += MIX_SECONDS;
                    if (ringNext) {
                        ring(w);
                    } else {
                        pattern(w, 1, 0f, BURST, BURST_SPEED, 1f);
                    }
                    ringNext = !ringNext;
                    w.cooldownLeft = 0f;
                    in.firing = true;
                }
            }
        }
        walk(in, dt, world.get(e, CharacterMotor.class).speed);
        states.touch(e, player, EnemyStates.CONTACT_DAMAGE, world, dt);
    }

    private static void turnAim(Intent in, float degrees) {
        in.aimX = MathUtils.sinDeg(degrees);
        in.aimZ = MathUtils.cosDeg(degrees);
    }

    /** Heads from {@link #at} for {@link #goal}, around the first piece of cover in the way. */
    private void walk(Intent in, float dt, float speed) {
        float dx = goal.x - at.x;
        float dz = goal.z - at.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (d < 0.05f) {
            in.moveX = 0f;
            in.moveZ = 0f;
            return;
        }
        float ux = dx / d;
        float uz = dz / d;
        float first = d;
        int blocked = -1;
        float blockedSide = 0f;
        for (int i = 0; i < cover.length; i++) {
            float cx = cover[i].x - at.x;
            float cz = cover[i].z - at.z;
            float along = cx * ux + cz * uz;
            float side = cx * uz - cz * ux;   // how far off the way it is
            if (along > 0f && along < first && Math.abs(side) < COVER[i][2]) {
                first = along;
                blocked = i;
                blockedSide = side;
            }
        }
        if (blocked >= 0) {
            float out = COVER[blocked][2] + AROUND;
            float way = blockedSide > 0f ? -out : out;   // past its nearer side
            dx = cover[blocked].x + uz * way - at.x;
            dz = cover[blocked].z - ux * way - at.z;
            float a = (float) Math.sqrt(dx * dx + dz * dz);
            if (a > 0.05f) {
                ux = dx / a;
                uz = dz / a;
            }
        }
        float pace = Math.min(1f, d / Math.max(1e-4f, speed * dt * 4f));   // slows into the stand, without circling it
        in.moveX = ux * pace;
        in.moveZ = uz * pace;
    }
}
