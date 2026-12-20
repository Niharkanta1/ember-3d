package dev.ember3d.games.tumble.weapon;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.player.PlayerStats;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.save.SaveData;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The salvager's weapons (F3-093): which of the four are owned, the ammo of each and the one held. Taking a weapon
 * writes its values into the player's {@code Weapon} and has the stats read them again, so upgrades apply to it
 * (F3-045). Shots of a weapon with ammo use one each; when it runs dry the blaster is taken. The lobber gun throws
 * grenades itself, as bouncing bodies on a lob to the point aimed at, in reach without a line of sight. Runs in
 * {@code FIXED} after the {@code WeaponSystem}; allocates nothing while playing.
 *
 * <pre>{@code
 * Arsenal arsenal = new Arsenal(world, prefabs, combat.weapons(), TumbleWeapons.read(assets), 9.81f);
 * world.addSystem(arsenal);
 * arsenal.setPlayer(player);
 * aiming.setTrigger(arsenal::fire);
 * }</pre>
 */
public final class Arsenal extends EntitySystem {

    /** A grenade lands no nearer than this, metres: its blast would reach the thrower. */
    public static final float NEAREST_THROW = 4.5f;
    /** A grenade's lob rises this far above the higher of its start and its point, metres... */
    private static final float LOB_RISE = 1.2f;
    /** ...and this much more for each metre of reach, so far throws arc high and roll little. */
    private static final float LOB_RISE_PER_METRE = 0.12f;
    /** A grenade goes off this long after it lands, seconds: a bounce or two. */
    private static final float SETTLE = 0.45f;
    /** Grenades leave this far above the gun, metres. */
    private static final float THROW_HEIGHT = 0.3f;

    private static final String HELD = "held";
    private static final String OWNED = "owned.";
    private static final String AMMO = "ammo.";

    private final PrefabLibrary prefabs;
    private final WeaponSystem weapons;
    private final TumbleWeapons kinds;
    private final float gravity;
    private final boolean[] owned;
    private final int[] ammo;
    private final Vector3 velocity = new Vector3();
    /** The throw's start velocity and fuse, refilled for each throw. */
    private final Map<String, Object> throwOverrides = new HashMap<>(4);
    private int player = World.NONE;
    private int held;
    private int lastShots;
    private float cooldown;
    private int thrown;

    /** @param gravity the physics' pull, m/s² (positive), for the grenades' lob */
    public Arsenal(World world, PrefabLibrary prefabs, WeaponSystem weapons, TumbleWeapons kinds, float gravity) {
        super(Phase.FIXED, world.family(Weapon.class, Stats.class));
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.weapons = Objects.requireNonNull(weapons, "weapons");
        this.kinds = Objects.requireNonNull(kinds, "kinds");
        if (gravity <= 0f) {
            throw new IllegalArgumentException("gravity must be above 0 (was " + gravity + ")");
        }
        this.gravity = gravity;
        owned = new boolean[kinds.size()];
        ammo = new int[kinds.size()];
        owned[0] = true;
    }

    /** The salvager; takes the held weapon into its hands. */
    public void setPlayer(int player) {
        this.player = player;
        PlayerStats.prepare(world().get(player, Stats.class));
        take(held);
    }

    public TumbleWeapons kinds() {
        return kinds;
    }

    // ---- what is carried ----

    public boolean owns(String id) {
        return owned[kinds.index(id)];
    }

    /** The weapon in the salvager's hands. */
    public WeaponKind held() {
        return kinds.at(held);
    }

    /** The held weapon's ammo; -1 for the blaster, which needs none. */
    public int ammo() {
        return ammo(kinds.at(held).id());
    }

    /** A weapon's ammo; -1 for one that needs none. */
    public int ammo(String id) {
        int i = kinds.index(id);
        return kinds.at(i).unlimited() ? -1 : ammo[i];
    }

    /** How much ammo of the weapon fits, with the upgrades; 0 for one that needs none. */
    public int capacity(String id) {
        int i = kinds.index(id);
        return capacity(i);
    }

    private int capacity(int i) {
        float share = player == World.NONE ? 1f : PlayerStats.ammoCapacity(world().get(player, Stats.class));
        return Math.round(kinds.at(i).ammo() * share);
    }

    /** Grenades thrown so far (tests). */
    public int thrown() {
        return thrown;
    }

    /**
     * Gives the weapon with full ammo and takes it. A weapon already owned is filled up.
     *
     * @return true when it was not owned before
     */
    public boolean give(String id) {
        int i = kinds.index(id);
        boolean first = !owned[i];
        owned[i] = true;
        ammo[i] = Math.max(ammo[i], capacity(i));
        take(i);
        return first;
    }

    /** Adds a share of each owned firing weapon's capacity to its ammo (an ammo box); grenades are apart. */
    public void refill(float share) {
        for (int i = 0; i < ammo.length; i++) {
            WeaponKind k = kinds.at(i);
            if (owned[i] && !k.unlimited() && !k.throwsGrenades()) {
                ammo[i] = Math.min(capacity(i), ammo[i] + Math.max(1, Math.round(capacity(i) * share)));
            }
        }
    }

    /** Adds grenades to every owned weapon that throws them (a grenade pack). */
    public void addGrenades(int count) {
        for (int i = 0; i < ammo.length; i++) {
            if (owned[i] && kinds.at(i).throwsGrenades()) {
                ammo[i] = Math.min(capacity(i), ammo[i] + count);
            }
        }
    }

    // ---- the hands ----

    /** Takes an owned weapon that has ammo; false otherwise. */
    public boolean equip(String id) {
        int i = kinds.index(id);
        if (!owned[i] || (!kinds.at(i).unlimited() && ammo[i] <= 0)) {
            return false;
        }
        take(i);
        return true;
    }

    /** Takes the next owned weapon with ammo, in {@link TumbleWeapons#ORDER}. */
    public void next() {
        for (int step = 1; step <= kinds.size(); step++) {
            int i = (held + step) % kinds.size();
            if (owned[i] && (kinds.at(i).unlimited() || ammo[i] > 0)) {
                take(i);
                return;
            }
        }
    }

    /**
     * Pulls the trigger towards {@code point} from the gun: shots through the {@code WeaponSystem}, or a grenade on a
     * lob, when the weapon is ready and has ammo. The player's aim calls it each step the fire action is held.
     */
    public void fire(int shooter, Vector3 gun, Vector3 point) {
        WeaponKind k = kinds.at(held);
        if (!k.throwsGrenades()) {
            if (k.unlimited() || ammo[held] > 0) {
                weapons.fireAt(shooter, gun, point);
            }
            return;
        }
        if (cooldown > 0f || ammo[held] <= 0) {
            return;
        }
        float dx = point.x - gun.x;
        float dz = point.z - gun.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (d < 1e-3f) {
            return;
        }
        float reach = Math.min(Math.max(d, NEAREST_THROW), k.range());
        float x = dx / d;
        float z = dz / d;
        float y0 = gun.y + THROW_HEIGHT;
        float y1 = point.y;
        float apex = Math.max(y0, y1) + LOB_RISE + LOB_RISE_PER_METRE * reach;
        float up = (float) Math.sqrt(2f * gravity * (apex - y0));
        float t = (up + (float) Math.sqrt(2f * gravity * (apex - y1))) / gravity;
        velocity.set(x * reach / t, up, z * reach / t);
        throwOverrides.put("RigidBody.startVelocity", velocity);
        throwOverrides.put("Grenade.fuse", t + SETTLE);
        prefabs.spawn(world(), k.grenade(), gun.x, y0, gun.z, throwOverrides);
        ammo[held]--;
        thrown++;
        cooldown = 1f / Math.max(0.1f, world().get(shooter, Weapon.class).rate);
    }

    @Override
    protected void process(int entity, float delta) {
        if (entity != player) {
            return;
        }
        cooldown = Math.max(0f, cooldown - delta);
        Weapon w = world().get(entity, Weapon.class);
        if (w.shots != lastShots) {
            if (!kinds.at(held).unlimited()) {
                ammo[held] = Math.max(0, ammo[held] - (w.shots - lastShots));
            }
            lastShots = w.shots;
        }
        if (!kinds.at(held).unlimited() && ammo[held] <= 0) {
            take(0);
        }
    }

    private void take(int i) {
        held = i;
        if (player == World.NONE) {
            return;
        }
        WeaponKind k = kinds.at(i);
        Weapon w = world().get(player, Weapon.class);
        if (!k.throwsGrenades()) {
            w.projectile = k.projectile();
        }
        w.rate = 1f / k.every();
        w.damage = k.damage();
        w.speed = k.speed();
        w.range = k.range();
        w.push = k.push();
        w.knockback = k.knockback();
        w.pierce = k.pierce();
        w.count = k.pellets();
        w.arc = k.arc();
        w.spread = k.spread();
        w.fireSound = k.sound();
        lastShots = w.shots;
        PlayerStats.rebaseWeapon(world().get(player, Stats.class));
    }

    // ---- saving ----

    /** Writes the owned weapons, their ammo and the held one. */
    public void save(SaveData into) {
        into.set(HELD, kinds.at(held).id());
        for (int i = 0; i < owned.length; i++) {
            String id = kinds.at(i).id();
            into.set(OWNED + id, owned[i]);
            into.set(AMMO + id, ammo[i]);
        }
    }

    /** Reads what {@link #save} wrote; unknown or missing values leave the blaster alone in the hands. */
    public void load(SaveData from) {
        for (int i = 0; i < owned.length; i++) {
            String id = kinds.at(i).id();
            owned[i] = i == 0 || from.getBool(OWNED + id, false);
            ammo[i] = owned[i] ? Math.max(0, from.getInt(AMMO + id, 0)) : 0;
        }
        String id = from.getString(HELD, TumbleWeapons.BLASTER);
        int i = TumbleWeapons.ORDER.indexOf(id);
        take(i >= 0 && owned[i] && (kinds.at(i).unlimited() || ammo[i] > 0) ? i : 0);
    }
}
