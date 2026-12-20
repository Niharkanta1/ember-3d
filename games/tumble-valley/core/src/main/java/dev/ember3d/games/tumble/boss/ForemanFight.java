package dev.ember3d.games.tumble.boss;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.games.tumble.enemy.AreaFights;
import dev.ember3d.games.tumble.enemy.EnemyData;
import dev.ember3d.games.tumble.enemy.GateBarriers;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.Explosion;
import dev.ember3d.kit.physics.Explosions;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.RoomEntered;
import java.util.Map;

/**
 * The fight in the Foreman's arena (F3-092): when the player first comes in, the gate closes behind and the Foreman
 * stands up in the ring; when it is down it breaks into big pieces (it does not fall as a ragdoll), the gate opens,
 * the arena is cleared and {@link ForemanDefeated} is published. Add {@link #system()} to the world in the fixed
 * phase before the {@code CharacterControllerSystem}.
 */
public final class ForemanFight {

    /** The pieces fly out at this speed and up at half of it, m/s. */
    private static final float PIECE_SPEED = 7f;
    private static final String BLAST = "explosion.stomp";
    private static final int ENEMY_LAYER = 1;

    private final World world;
    private final EventBus events;
    private final ValleyWorld valley;
    private final ForemanData data;
    private final PrefabLibrary prefabs;
    private final Explosions explosions;
    private final GateBarriers barriers;
    private final ForemanSystem system;
    private final BarrelRack racks;
    private final AreaPlan arena;
    private final Explosion blast = new Explosion();
    private final Vector3 at = new Vector3();
    private final Vector3 pieceVelocity = new Vector3();
    private final Map<String, Object> pieceOverrides = Map.of("RigidBody.startVelocity", pieceVelocity);
    private int foreman = World.NONE;
    private int player = World.NONE;
    private boolean begun;
    private boolean defeated;
    private float seconds;

    public ForemanFight(World world, EventBus events, ValleyWorld valley, ForemanData data, EnemyData enemies,
            PrefabLibrary prefabs, Explosions explosions, AreaFights fights) {
        this.world = world;
        this.events = events;
        this.valley = valley;
        this.data = data;
        this.prefabs = prefabs;
        this.explosions = explosions;
        arena = valley.rule().plan(valley.layout(), valley.bossRoom());
        if (arena.place() == null) {
            throw new IllegalStateException("The boss's " + arena.name() + " has no arena place");
        }
        barriers = new GateBarriers(world, valley.ground()::heightAt, enemies.barrierHeight);
        racks = new BarrelRack(world, prefabs, data, arena.place());
        system = new ForemanSystem(world, events, data, enemies, explosions, prefabs, fights, racks, data.rimHeight);
        events.on(RoomEntered.class, this::entered);
        events.on(Died.class, this::died);
    }

    /** The system that runs the Foreman's phases. */
    public ForemanSystem system() {
        return system;
    }

    public void setPlayer(int player) {
        this.player = player;
        system.setPlayer(player);
    }

    private void entered(RoomEntered e) {
        if (begun || !valley.isHome(e.layout()) || e.room() != valley.bossRoom()
                || valley.state().isCleared(valley.layout(), e.room())) {
            return;
        }
        begin();
    }

    /** Closes the gate and brings the Foreman to the middle of the ring. */
    public void begin() {
        begun = true;
        arena.place().toWorld(data.arenaX, 0f, data.arenaZ, at);
        foreman = prefabs.spawn(world, data.prefab, at.x, at.y + 0.05f, at.z);
        Foreman f = world.get(foreman, Foreman.class);
        f.barrelLeft = data.barrelEvery * 0.5f;
        barriers.close(arena);
    }

    /** Gives the fight up (the player died): the Foreman goes and the gate opens; coming back begins it again. */
    public void abandon() {
        if (!begun || defeated) {
            return;
        }
        if (foreman != World.NONE && world.isAlive(foreman)) {
            world.destroy(foreman);
        }
        foreman = World.NONE;
        barriers.open();
        begun = false;
        seconds = 0f;
    }

    /** Each frame: the fight's clock. */
    public void update(float delta) {
        if (begun && !defeated) {
            seconds += delta;
        }
    }

    private void died(Died d) {
        if (d.entity() != foreman || defeated) {
            return;
        }
        defeated = true;
        world.transforms().getWorldPosition(foreman, at);
        for (int i = 0; i < data.parts; i++) {
            float angle = i * MathUtils.PI2 / Math.max(1, data.parts);
            float x = at.x + MathUtils.cos(angle);
            float z = at.z + MathUtils.sin(angle);
            pieceVelocity.set(MathUtils.cos(angle) * PIECE_SPEED, PIECE_SPEED * 0.5f,
                    MathUtils.sin(angle) * PIECE_SPEED);
            prefabs.spawn(world, data.part, x, at.y + 1.5f + (i % 3) * 1.2f, z, pieceOverrides);
        }
        Explosion values = explosions.defined(BLAST);
        if (values != null) {
            blast.set(values);
            blast.centre.set(at);
            blast.owner = foreman;
            blast.damage = 0f;
            blast.mask = ~(1 << ENEMY_LAYER);
            explosions.explode(blast);
        }
        world.destroy(foreman);
        foreman = World.NONE;
        barriers.open();
        valley.state().setCleared(valley.layout(), valley.bossRoom());
        events.publish(new RoomCleared(valley.layout(), valley.bossRoom()));
        events.publish(new ForemanDefeated(valley.bossRoom(), seconds));
    }

    /** The Foreman, or {@code World.NONE} before and after the fight. */
    public int foreman() {
        return foreman;
    }

    public boolean begun() {
        return begun;
    }

    public boolean defeated() {
        return defeated;
    }

    /** Its health as a share of the most, 0 to 1; 0 when there is none. */
    public float health() {
        Health h = foreman == World.NONE ? null : world.get(foreman, Health.class);
        return h == null ? 0f : Math.max(0, h.current < 0 ? h.max : h.current) / (float) h.max;
    }

    /** Its phase, 0 to 2, or -1 when there is none. */
    public int phase() {
        Foreman f = foreman == World.NONE ? null : world.get(foreman, Foreman.class);
        return f == null ? -1 : f.phase;
    }

    /** The arena's plan. */
    public AreaPlan arena() {
        return arena;
    }

    public BarrelRack racks() {
        return racks;
    }

    public GateBarriers barriers() {
        return barriers;
    }
}
