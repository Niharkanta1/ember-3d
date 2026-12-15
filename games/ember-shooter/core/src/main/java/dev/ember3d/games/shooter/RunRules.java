package dev.ember3d.games.shooter;

import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemTaken;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.RoomFightStarted;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import java.util.ArrayList;
import java.util.List;

/**
 * The run's rules (F3-050): sector (0, 0)'s exits stay locked until the Warden falls, a death costs half the unspent
 * scrap, and the {@link RunTotals} are counted. Create it after {@code Rooms}, which gives the doors their
 * {@link Door} on {@link RoomLoaded}.
 */
final class RunRules {

    /** The exits' lock tag; no key has it, so only {@link BossDefeated} opens them. */
    static final String EXIT_LOCK = "warden";

    private final World world;
    private final WorldStreamer streamer;
    private final int player;
    private final RunTotals totals;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private SectorLayout fight;
    private int fightRoom = -1;
    private boolean defeated;
    private int lastLoss;

    /** @param first the layout of sector (0, 0), whose boss room says whether the Warden is defeated */
    RunRules(World world, EventBus events, WorldStreamer streamer, WorldState state, SectorLayout first,
            int player, RunTotals totals) {
        this.world = world;
        this.streamer = streamer;
        this.player = player;
        this.totals = totals;
        for (int r = 0; r < first.roomCount(); r++) {
            defeated |= first.room(r).role().equals("boss") && state.isCleared(first, r);
        }
        subscriptions.add(events.on(RoomLoaded.class, e -> {
            if (!defeated) {
                setLocks(e.layout(), e.room(), EXIT_LOCK);
            }
        }));
        subscriptions.add(events.on(BossDefeated.class, e -> {
            defeated = true;
            for (int r = 0; r < e.layout().roomCount(); r++) {
                setLocks(e.layout(), r, null);
            }
        }));
        subscriptions.add(events.on(RoomFightStarted.class, e -> {
            fight = e.layout();
            fightRoom = e.room();
        }));
        subscriptions.add(events.on(RoomCleared.class, e -> {
            if (e.layout() == fight && e.room() == fightRoom) {   // rooms without a fight clear on entry
                totals.fights++;
                fight = null;
            }
        }));
        subscriptions.add(events.on(ItemTaken.class, e -> {
            if (e.taker() == player && e.item().equals(ShooterLoot.SCRAP)) {
                totals.scrap += e.count();
            }
        }));
        subscriptions.add(events.on(Died.class, this::died));
    }

    void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
    }

    boolean wardenDefeated() {
        return defeated;
    }

    /** The scrap the last death cost. */
    int lastLoss() {
        return lastLoss;
    }

    private void died(Died e) {
        if (e.entity() == player) {
            totals.deaths++;
            Inventory inventory = world.get(player, Inventory.class);
            lastLoss = inventory.count(ShooterLoot.SCRAP) / 2;
            if (lastLoss > 0) {
                inventory.remove(ShooterLoot.SCRAP, lastLoss);
            }
            return;
        }
        Team team = world.get(e.entity(), Team.class);
        if (team != null && team.id == RunScene.TEAM_ENEMY) {
            totals.kills++;
        }
    }

    /** Sets the lock of a loaded room's exits, in the Warden's sector only. */
    private void setLocks(SectorLayout layout, int room, String lock) {
        if (layout.sectorX() != 0 || layout.sectorZ() != 0) {
            return;
        }
        for (SectorLayout.Exit x : layout.exits()) {
            if (x.room() != room) {
                continue;
            }
            int piece = streamer.piece(layout, room, x.socket());
            Door d = world.isAlive(piece) ? world.get(piece, Door.class) : null;
            if (d != null) {
                d.lock = lock;
                d.warned = false;
            }
        }
    }

    /** The victory screen's lines. */
    static List<String> summary(RunTotals totals, float playSeconds, int upgrades) {
        int minutes = Math.round(playSeconds / 60f);
        return List.of("Time  " + (minutes < 1 ? "under 1 min" : minutes + " min"), "Fights won  " + totals.fights,
                "Enemies defeated  " + totals.kills, "Deaths  " + totals.deaths, "Scrap earned  " + totals.scrap,
                "Upgrades  " + upgrades);
    }
}
