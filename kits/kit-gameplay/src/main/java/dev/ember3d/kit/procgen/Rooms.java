package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Spawned;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.common.Team;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;

/**
 * Makes streamed rooms play (F3-041): tracks the player's room by the grid, runs room fights (doors shut until the
 * room's hostiles and fight spawners are done, then the room is cleared for good), opens doors as the player walks up
 * to them, needs keys for locked doors, and spawns and picks up keys. State goes to {@link WorldState}.
 *
 * <p>A room has a fight when one of its level entities has {@link Health} and a {@link Team} other than 0 and the
 * player's, or it has a {@link Spawner} whose {@code waitFor} is {@link #FIGHT}. Create it after the
 * {@link WorldState}; call {@link #update} once a frame after the streamer's. Allocates nothing per frame when nothing
 * changes.
 */
@PublicApi
public final class Rooms {

    /** The {@code Spawner.waitFor} of a room's fight spawners: they start when the fight does. */
    public static final String FIGHT = "room.fight";

    private static final Log LOG = Log.get("procgen");

    /** A loaded room's fight and key bookkeeping. */
    private static final class Info {
        final SectorLayout layout;
        final int room;
        final IntArray hostiles = new IntArray();
        final IntArray spawners = new IntArray();
        final IntArray spawned = new IntArray();
        final IntArray doors = new IntArray();
        int key = World.NONE;
        String keyTag;

        Info(SectorLayout layout, int room) {
            this.layout = layout;
            this.room = room;
        }

        boolean hasFight() {
            return hostiles.size > 0 || spawners.size > 0;
        }
    }

    /** Where a door piece belongs: one of its rooms and that room's socket. */
    private record DoorRef(SectorLayout layout, int room, int socket) {
    }

    private final World world;
    private final EventBus events;
    private final WorldStreamer streamer;
    private final WorldState state;
    private final PrefabLibrary prefabs;
    private final RoomsSettings settings;
    private final float cell;
    private final int grid;

    private final List<Info> rooms = new ArrayList<>();
    private final IntMap<DoorRef> doors = new IntMap<>();
    private final List<Subscription> subscriptions = new ArrayList<>(3);
    private final IntArray deadDoors = new IntArray();
    private final Vector3 middle = new Vector3();

    private Info current;
    private Info fight;

    /**
     * @throws IllegalArgumentException if the manifest does not list {@code settings.keyPrefab()}
     */
    public Rooms(World world, EventBus events, WorldStreamer streamer, WorldState state, PrefabLibrary prefabs,
            RoomsSettings settings) {
        if (!prefabs.contains(settings.keyPrefab())) {
            throw new IllegalArgumentException("The key prefab \"" + settings.keyPrefab() + "\" is not in the manifest");
        }
        this.world = world;
        this.events = events;
        this.streamer = streamer;
        this.state = state;
        this.prefabs = prefabs;
        this.settings = settings;
        this.cell = streamer.settings().cellSize();
        this.grid = streamer.generator().rules().grid();
        subscriptions.add(events.on(RoomLoaded.class, this::onLoaded));
        subscriptions.add(events.on(RoomUnloading.class, this::onUnloading));
        subscriptions.add(events.on(Spawned.class, this::onSpawned));
    }

    /** Cancels the subscriptions. */
    public void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
    }

    /** The layout of the room the player is in, or null between rooms. */
    public SectorLayout currentLayout() {
        return current == null ? null : current.layout;
    }

    /** The room the player is in, or -1 between rooms (in a doorway, or outside every loaded room). */
    public int currentRoom() {
        return current == null ? -1 : current.room;
    }

    /** Whether a room fight is running. */
    public boolean inFight() {
        return fight != null;
    }

    /** The middle of sector (sx, sz)'s safe room at floor height, where a player returns after a death. */
    public Vector3 safeRoomPosition(int sx, int sz, Vector3 out) {
        SectorLayout layout = streamer.layout(sx, sz);
        if (layout == null) {
            layout = streamer.generator().generate(streamer.worldSeed(), sx, sz);
        }
        return middleOf(layout, layout.safeRoom(), out);
    }

    /**
     * Abandons a running fight (after a death): the room's fight spawners are reset, what they spawned is destroyed,
     * its doors go back to their saved state, and the room stays uncleared.
     */
    public void abortFight() {
        if (fight == null) {
            return;
        }
        Info f = fight;
        fight = null;
        current = null;
        for (int i = 0; i < f.spawners.size; i++) {
            Spawner s = world.get(f.spawners.get(i), Spawner.class);
            if (s != null) {
                s.started = false;
                s.spawned = 0;
                s.wait = -1f;
            }
        }
        for (int i = 0; i < f.spawned.size; i++) {
            if (world.isAlive(f.spawned.get(i))) {
                world.destroy(f.spawned.get(i));
            }
        }
        f.spawned.clear();
        shut(f, false);
        events.publish(new RoomFightAborted(f.layout, f.room));
    }

    /** One frame: the player's room, the fight, doors and keys. Does nothing while the player entity is dead. */
    public void update(int player, float delta) {
        if (!world.isAlive(player)) {
            return;
        }
        Transform t = world.get(player, Transform.class);
        if (t == null) {
            return;
        }
        float x = t.position.x;
        float z = t.position.z;
        track(x, z);
        if (fight != null && fightOver(fight)) {
            Info f = fight;
            fight = null;
            state.setCleared(f.layout, f.room);
            shut(f, false);
            events.publish(new RoomCleared(f.layout, f.room));
        }
        moveDoors(x, z, delta);
        takeKeys(x, z);
    }

    // ---- the player's room ----

    private void track(float x, float z) {
        Info now = null;
        SectorLayout layout = streamer.layout(streamer.sectorX(x), streamer.sectorZ(z));
        if (layout != null) {
            int wx = (int) Math.floor((x + cell / 2f) / cell);
            int wz = (int) Math.floor((z + cell / 2f) / cell);
            int r = layout.roomAt(wx - layout.sectorX() * grid, wz - layout.sectorZ() * grid);
            if (r >= 0 && insideBy(layout, r, x, z, settings.enterInset())) {
                now = info(layout, r);
            }
        }
        if (now == current) {
            return;
        }
        current = now;
        if (now == null) {
            return;
        }
        state.setVisited(now.layout, now.room);
        events.publish(new RoomEntered(now.layout, now.room));
        if (fight != null || state.isCleared(now.layout, now.room)) {
            return;
        }
        if (now.hasFight()) {
            fight = now;
            shut(now, true);
            for (int i = 0; i < now.spawners.size; i++) {
                Spawner s = world.get(now.spawners.get(i), Spawner.class);
                if (s != null) {
                    s.started = true;
                }
            }
            events.publish(new RoomFightStarted(now.layout, now.room));
        } else {
            state.setCleared(now.layout, now.room);
            events.publish(new RoomCleared(now.layout, now.room));
        }
    }

    private boolean fightOver(Info f) {
        for (int i = 0; i < f.spawners.size; i++) {
            Spawner s = world.get(f.spawners.get(i), Spawner.class);
            if (s != null && (s.total <= 0 || s.spawned < s.total)) {
                return false;
            }
        }
        return !anyAlive(f.hostiles) && !anyAlive(f.spawned);
    }

    private boolean anyAlive(IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            if (world.isAlive(e)) {
                Health h = world.get(e, Health.class);
                if (h == null || !h.dead) {
                    return true;
                }
            }
        }
        return false;
    }

    private void shut(Info room, boolean shut) {
        for (int i = 0; i < room.doors.size; i++) {
            Door d = world.get(room.doors.get(i), Door.class);
            if (d != null) {
                d.shut = shut;
            }
        }
    }

    // ---- doors and keys ----

    private void moveDoors(float x, float z, float delta) {
        float open2 = settings.openDistance() * settings.openDistance();
        for (IntMap.Entry<DoorRef> e : doors.entries()) {
            int piece = e.key;
            if (!world.isAlive(piece)) {
                deadDoors.add(piece);
                continue;
            }
            Door d = world.get(piece, Door.class);
            Transform t = world.get(piece, Transform.class);
            if (d == null || t == null) {
                continue;
            }
            float dx = t.position.x - x;
            float dz = t.position.z - z;
            boolean near = dx * dx + dz * dz <= open2;
            if (!near) {
                d.warned = false;
            } else if (!d.open && !d.shut) {
                DoorRef ref = e.value;
                if (d.lock != null && !state.isKeyTaken(ref.layout(), d.lock)) {
                    if (!d.warned) {
                        d.warned = true;
                        events.publish(new DoorLocked(ref.layout(), ref.room(), ref.socket(), d.lock));
                    }
                } else {
                    d.open = true;
                    state.setOpen(ref.layout(), ref.room(), ref.socket(), true);
                    events.publish(new DoorOpened(ref.layout(), ref.room(), ref.socket()));
                }
            }
            float target = d.open && !d.shut ? d.travel : 0f;
            if (d.slide != target) {
                float step = d.speed * delta;
                d.slide = d.slide < target ? Math.min(target, d.slide + step) : Math.max(target, d.slide - step);
                t.position.y = d.baseY - d.slide;
            }
        }
        for (int i = 0; i < deadDoors.size; i++) {
            doors.remove(deadDoors.get(i));
        }
        deadDoors.clear();
    }

    private void takeKeys(float x, float z) {
        float pickup2 = settings.pickupDistance() * settings.pickupDistance();
        for (int i = 0; i < rooms.size(); i++) {
            Info r = rooms.get(i);
            if (r.key == World.NONE || !world.isAlive(r.key)) {
                continue;
            }
            Transform t = world.get(r.key, Transform.class);
            float dx = t.position.x - x;
            float dz = t.position.z - z;
            if (dx * dx + dz * dz <= pickup2) {
                world.destroy(r.key);
                r.key = World.NONE;
                state.setKeyTaken(r.layout, r.keyTag);
                events.publish(new KeyTaken(r.layout, r.keyTag));
            }
        }
    }

    // ---- room events ----

    private void onLoaded(RoomLoaded e) {
        Info info = new Info(e.layout(), e.room());
        IntArray entities = e.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            if (!world.isAlive(entity)) {
                continue;   // removed for good (F3-040)
            }
            Health h = world.get(entity, Health.class);
            Team team = world.get(entity, Team.class);
            if (h != null && !h.dead && team != null && team.id != 0 && team.id != settings.playerTeam()) {
                info.hostiles.add(entity);
            }
            Spawner s = world.get(entity, Spawner.class);
            if (s != null && FIGHT.equals(s.waitFor)) {
                info.spawners.add(entity);
                if (s.total <= 0) {
                    LOG.warn("Room " + e.layout().roomKey(e.room()) + " ("
                            + e.layout().room(e.room()).module().asset()
                            + ") has a fight spawner with no total: the room can never be cleared");
                }
            }
        }
        RoomModule module = e.layout().room(e.room()).module();
        for (int s = 0; s < module.socketCount(); s++) {
            int piece = streamer.piece(e.layout(), e.room(), s);
            RoomBuilder.Piece kind = WorldStreamer.kindOf(e.layout(), e.room(), s);
            if (piece == World.NONE || kind == RoomBuilder.Piece.CAP) {
                continue;
            }
            info.doors.add(piece);
            if (!doors.containsKey(piece)) {
                doors.put(piece, new DoorRef(e.layout(), e.room(), s));
                Door d = world.get(piece, Door.class);
                if (d == null) {
                    d = world.add(piece, new Door());
                }
                Transform t = world.get(piece, Transform.class);
                d.baseY = t == null ? 0f : t.position.y;
                d.lock = lockOf(e.layout(), e.room(), s);
                d.open = state.isOpen(e.layout(), e.room(), s);
                d.slide = d.open ? d.travel : 0f;
                if (t != null) {
                    t.position.y = d.baseY - d.slide;
                }
            }
        }
        for (SectorLayout.Key k : e.layout().keys()) {
            if (k.room() == e.room() && !state.isKeyTaken(e.layout(), k.tag())) {
                middleOf(e.layout(), e.room(), middle);
                info.key = prefabs.spawn(world, settings.keyPrefab(), middle.x, middle.y, middle.z);
                info.keyTag = k.tag();
            }
        }
        rooms.add(info);
    }

    private void onUnloading(RoomUnloading e) {
        for (int i = 0; i < rooms.size(); i++) {
            Info r = rooms.get(i);
            if (r.layout == e.layout() && r.room == e.room()) {
                if (r == fight) {
                    abortFight();
                }
                if (r == current) {
                    current = null;
                }
                if (r.key != World.NONE && world.isAlive(r.key)) {
                    world.destroy(r.key);
                }
                rooms.remove(i);
                return;
            }
        }
    }

    private void onSpawned(Spawned e) {
        if (fight != null && fight.spawners.contains(e.spawner())) {
            fight.spawned.add(e.entity());
        }
    }

    // ---- helpers ----

    private Info info(SectorLayout layout, int room) {
        for (int i = 0; i < rooms.size(); i++) {
            Info r = rooms.get(i);
            if (r.layout == layout && r.room == room) {
                return r;
            }
        }
        return null;
    }

    private static String lockOf(SectorLayout layout, int room, int socket) {
        for (SectorLayout.Connection c : layout.connections()) {
            if ((c.roomA() == room && c.socketA() == socket) || (c.roomB() == room && c.socketB() == socket)) {
                return c.lock();
            }
        }
        return null;
    }

    /** Whether (x, z) is at least {@code inset} metres inside the room's footprint. */
    private boolean insideBy(SectorLayout layout, int room, float x, float z, float inset) {
        SectorLayout.Room r = layout.room(room);
        float h = cell / 2f;
        // the cell under the player is the room's, so only the footprint's outer edges matter
        int wx = (int) Math.floor((x + h) / cell);
        int wz = (int) Math.floor((z + h) / cell);
        for (int side = 0; side < 4; side++) {
            int nx = wx + RoomGrid.stepX(side);
            int nz = wz + RoomGrid.stepZ(side);
            int lx = nx - layout.sectorX() * grid;
            int lz = nz - layout.sectorZ() * grid;
            if (layout.roomAt(lx, lz) == r.index()) {
                continue;   // the room goes on that way
            }
            float edge = switch (side) {
                case 0 -> (wz * cell + h) - z;
                case 1 -> (wx * cell + h) - x;
                case 2 -> z - (wz * cell - h);
                default -> x - (wx * cell - h);
            };
            if (edge < inset) {
                return false;
            }
        }
        return true;
    }

    private Vector3 middleOf(SectorLayout layout, int room, Vector3 out) {
        SectorLayout.Room r = layout.room(room);
        int t = r.turns();
        int w = r.module().width() - 1;
        int d = r.module().depth() - 1;
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int c = 0; c < 4; c++) {
            int i = (c & 1) == 0 ? 0 : w;
            int j = (c & 2) == 0 ? 0 : d;
            float cx = (layout.worldCellX(r) + RoomGrid.turnX(i, j, t)) * cell;
            float cz = (layout.worldCellZ(r) + RoomGrid.turnZ(i, j, t)) * cell;
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
            minZ = Math.min(minZ, cz);
            maxZ = Math.max(maxZ, cz);
        }
        return out.set((minX + maxX) / 2f, 0f, (minZ + maxZ) / 2f);
    }
}
