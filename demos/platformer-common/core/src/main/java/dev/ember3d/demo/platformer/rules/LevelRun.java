package dev.ember3d.demo.platformer.rules;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.collision.TriggerExited;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.demo.platformer.component.Checkpoint;
import dev.ember3d.demo.platformer.component.Coin;
import dev.ember3d.demo.platformer.component.Crystal;
import dev.ember3d.demo.platformer.component.CrystalGate;
import dev.ember3d.demo.platformer.component.EnvironmentZone;
import dev.ember3d.demo.platformer.component.Goal;
import dev.ember3d.demo.platformer.component.Hazard;
import dev.ember3d.demo.platformer.component.LiftCall;
import dev.ember3d.demo.platformer.component.SpringPad;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.Crushed;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.scene3d.Level;

/**
 * One run through a level: where the hero comes back to, hearts, coins, falls and time. Everything it reacts to is a
 * zone of the level's map with a component of {@code dev.ember3d.demo.platformer.component}.
 *
 * <p>A fall or spikes cost a heart and bring the hero back to the last checkpoint, with the loose things put back.
 * Without a heart left the hero starts there with all of them again; taken coins stay taken.
 */
public final class LevelRun {

    public static final int MAX_HEARTS = 3;
    public static final String HERO_PREFAB = "prefab.hero";
    /** The tag of the spawn point where the hero starts. */
    public static final String HERO_SPAWN = "player";

    /** Seconds between being hurt and standing at the checkpoint. */
    private static final float RETURN_SECONDS = 0.7f;
    /** The hero appears this far above the ground, in metres. */
    private static final float SPAWN_CLEARANCE = 0.05f;
    /** Below the lowest hazard, loose bodies come back by themselves; in metres. */
    private static final float LOST_DEPTH = 5f;
    /** Seconds between two looks at where the hero stands; the last but one is the bank it comes back to. */
    private static final float BANK_INTERVAL = 0.4f;

    private final World world;
    private final PrefabLibrary prefabs;
    private final Level level;
    private final LevelRunListener listener;
    private final PropReset props;
    private final Vector3 checkpointPlace = new Vector3();
    private final Vector3 returnPoint = new Vector3();
    private final Vector3 bank = new Vector3();
    private final Vector3 newestBank = new Vector3();
    private final IntArray environments = new IntArray();
    private final float lostHeight;
    private final int coinCount;
    private final int hiddenCoinCount;
    private final int crystalCount;

    private int hero = World.NONE;
    private int checkpoint = World.NONE;
    private int checkpointOrder;
    private int liftCall = World.NONE;
    private float returnIn;
    private float bankIn;
    private int hearts = MAX_HEARTS;
    private int coins;
    private int hiddenCoins;
    private int crystals;
    private int falls;
    private float seconds;
    private boolean finished;

    /**
     * @param level loaded, with its bodies made
     * @throws IllegalArgumentException if the level has no start or no goal
     */
    public LevelRun(World world, Physics physics, EventBus events, PrefabLibrary prefabs, Level level,
            LevelRunListener listener) {
        this.world = world;
        this.prefabs = prefabs;
        this.level = level;
        this.listener = listener;
        IntArray starts = level.spawnPoints(HERO_SPAWN, new IntArray());
        if (starts.size == 0) {
            throw new IllegalArgumentException("The level " + level.asset() + " has no spawn point '" + HERO_SPAWN + "'");
        }
        if (world.family(Goal.class).entities().size == 0) {
            throw new IllegalArgumentException("The level " + level.asset() + " has no Goal");
        }
        checkpointPlace.set(world.get(starts.first(), Transform.class).position);
        returnPoint.set(checkpointPlace);
        props = new PropReset(world, physics);
        lostHeight = lowestHazard() - LOST_DEPTH;
        IntArray all = world.family(Coin.class).entities();
        int hidden = 0;
        for (int i = 0; i < all.size; i++) {
            hidden += world.get(all.get(i), Coin.class).hidden ? 1 : 0;
        }
        coinCount = all.size;
        hiddenCoinCount = hidden;
        crystalCount = world.family(Crystal.class).entities().size;
        events.on(TriggerEntered.class, e -> entered(e.trigger(), e.entity()));
        events.on(TriggerExited.class, e -> left(e.trigger(), e.entity()));
        events.on(Crushed.class, e -> {
            if (e.entity() == hero) {
                hurt(1, checkpointPlace);
            }
        });
    }

    private float lowestHazard() {
        float lowest = 0f;
        IntArray hazards = world.family(Hazard.class, Transform.class).entities();
        for (int i = 0; i < hazards.size; i++) {
            lowest = Math.min(lowest, world.get(hazards.get(i), Transform.class).position.y);
        }
        return lowest;
    }

    /** Brings the hero to the start. */
    public void start() {
        spawnHero();
    }

    /** Starts the run somewhere else than at the spawn point, for playing from the editor. */
    public void startAt(Vector3 place) {
        checkpointPlace.set(place);
        returnPoint.set(place);
        spawnHero();
    }

    /** Once a frame with the game's time, which stands still while the game is paused. */
    public void update(float delta) {
        if (!finished) {
            seconds += delta;
        }
        props.restoreFallen(lostHeight);
        if (hero != World.NONE && world.get(hero, Transform.class).position.y < lostHeight) {
            hurt(1, checkpointPlace);
        }
        if (hero != World.NONE) {
            rememberBank(delta);
        } else {
            returnIn -= delta;
            if (returnIn <= 0f) {
                props.restoreAll();
                spawnHero();
            }
        }
    }

    private void spawnHero() {
        liftCall = World.NONE;
        environments.clear();
        bank.set(returnPoint);
        newestBank.set(returnPoint);
        hero = prefabs.spawn(world, HERO_PREFAB, returnPoint.x, returnPoint.y + SPAWN_CLEARANCE, returnPoint.z);
        listener.heroSpawned(hero);
    }

    private void rememberBank(float delta) {
        bankIn -= delta;
        CharacterController controller = world.get(hero, CharacterController.class);
        RigidBody ground = controller.ground == World.NONE ? null : world.get(controller.ground, RigidBody.class);
        if (bankIn <= 0f && controller.grounded && ground != null && ground.type == RigidBody.Type.STATIC) {
            bankIn = BANK_INTERVAL;
            bank.set(newestBank);
            newestBank.set(world.get(hero, Transform.class).position);
        }
    }

    private void entered(int zone, int entity) {
        if (entity != hero || finished) {
            return;
        }
        Coin coin = world.get(zone, Coin.class);
        if (coin != null) {
            take(zone, coin);
            return;
        }
        if (world.has(zone, Crystal.class)) {
            takeCrystal(zone);
            return;
        }
        Checkpoint reached = world.get(zone, Checkpoint.class);
        if (reached != null && zone != checkpoint && (reached.order == 0 || reached.order > checkpointOrder)) {
            reach(zone, reached.order);
        }
        EnvironmentZone environment = world.get(zone, EnvironmentZone.class);
        if (environment != null) {
            environments.add(zone);
            listener.environmentEntered(environment.environment, environment.blendSeconds);
        }
        SpringPad spring = world.get(zone, SpringPad.class);
        if (spring != null) {
            world.get(hero, Jump.class).launch(spring.height);
            listener.springUsed(world.get(zone, Transform.class).position);
        }
        if (world.has(zone, LiftCall.class)) {
            liftCall = zone;
        }
        if (world.has(zone, Goal.class)) {
            finished = true;
            listener.finished();
            return;
        }
        Hazard hazard = world.get(zone, Hazard.class);
        if (hazard != null) {
            hurt(hazard.damage, hazard.returnsToBank ? bank : checkpointPlace);
        }
    }

    private void left(int zone, int entity) {
        if (entity != hero) {
            return;
        }
        if (zone == liftCall) {
            liftCall = World.NONE;
        }
        int index = environments.indexOf(zone);
        if (index >= 0) {
            environments.removeIndex(index);
            if (index == environments.size && index > 0) {   // the one shown: back to the one around it
                EnvironmentZone around = world.get(environments.peek(), EnvironmentZone.class);
                listener.environmentEntered(around.environment, around.blendSeconds);
            }
        }
    }

    private void take(int zone, Coin coin) {
        coins++;
        hiddenCoins += coin.hidden ? 1 : 0;
        listener.coinTaken(world.get(zone, Transform.class).position);
        world.destroy(zone);
    }

    private void takeCrystal(int zone) {
        crystals++;
        Vector3 place = world.get(zone, Transform.class).position;
        if (crystals == crystalCount) {
            IntArray gates = world.family(CrystalGate.class, PathMover.class).entities();
            for (int i = 0; i < gates.size; i++) {
                world.get(gates.get(i), PathMover.class).running = true;
            }
        }
        listener.crystalTaken(place, crystalCount - crystals);
        world.destroy(zone);
    }

    private void reach(int zone, int order) {
        checkpoint = zone;
        checkpointOrder = order;
        checkpointPlace.set(world.get(zone, Transform.class).position);
        listener.checkpointReached(zone);
    }

    private void hurt(int damage, Vector3 comesBackTo) {
        if (hero == World.NONE || finished) {
            return;
        }
        returnPoint.set(comesBackTo);
        falls++;
        hearts -= damage;
        if (hearts <= 0) {
            hearts = MAX_HEARTS;
        }
        listener.heroHurt(world.get(hero, Transform.class).position);
        world.destroy(hero);
        hero = World.NONE;
        returnIn = RETURN_SECONDS;
    }

    /** Gives the hero back to the last checkpoint at the price of a heart: for a player who is stuck. */
    public void giveUp() {
        hurt(1, checkpointPlace);
    }

    /** Whether a lift can be called from where the hero stands. */
    public boolean canCallLift() {
        return liftMover() != null;
    }

    /** Sends the lift on its way, if one can be called from here. */
    public void callLift() {
        PathMover lift = liftMover();
        if (lift != null) {
            lift.running = true;
        }
    }

    private PathMover liftMover() {
        LiftCall call = liftCall == World.NONE ? null : world.get(liftCall, LiftCall.class);
        int lift = call == null ? World.NONE : level.find(call.lift);
        return lift == World.NONE ? null : world.get(lift, PathMover.class);
    }

    /** The hero, or {@link World#NONE} while there is none after a fall. */
    public int hero() {
        return hero;
    }

    public int hearts() {
        return hearts;
    }

    public int coins() {
        return coins;
    }

    public int coinCount() {
        return coinCount;
    }

    public int hiddenCoins() {
        return hiddenCoins;
    }

    public int hiddenCoinCount() {
        return hiddenCoinCount;
    }

    public int crystals() {
        return crystals;
    }

    /** 0 in a level without crystals. */
    public int crystalCount() {
        return crystalCount;
    }

    public int falls() {
        return falls;
    }

    /** Seconds played, without pauses; it stops at the goal. */
    public float seconds() {
        return seconds;
    }

    public boolean finished() {
        return finished;
    }
}
