package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.audio.Audio;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.collision.RayHit;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Despawn;
import dev.ember3d.kit.common.EntityPool;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Team;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pooled projectiles on the ground plane (F3-029). {@link #fire} takes an entity from the pool of the weapon's
 * projectile prefab (an instanced model, normally) and remembers the shot; every fixed step each projectile moves in
 * pieces of at most {@value #MAX_PIECE} m and, at each piece, looks for what its circle overlaps at its height:
 * <ul>
 *   <li>a <b>target</b> (an entity with {@link Hurtbox} and living {@link Health}, not the owner, of another
 *       {@link Team}, not hit before by this projectile) is damaged through {@link HealthSystem#damage} with knockback
 *       along the flight; an invulnerable one is passed through; after a hit the projectile goes on while it has
 *       pierce left;</li>
 *   <li>a <b>wall</b> (a non-trigger collider without {@link Mover} or {@link Health}) ends it at its surface, with the
 *       weapon's impact decal facing out of the wall.</li>
 * </ul>
 * A projectile also ends at its range; ending returns its entity to the pool. {@link ProjectileImpact} is queued at
 * every hit and wall. The projectiles' values are kept here, not in components: a pooled entity's components are
 * attached only after the system that obtained it. Add it after the {@link WeaponSystem} and before the
 * {@code CollisionSystem}.
 */
@PublicApi
public final class ProjectileSystem extends EntitySystem {

    /** The longest piece a projectile moves between overlap tests, metres. */
    public static final float MAX_PIECE = 0.25f;

    private static final Log LOG = Log.get("combat");

    /** No entity has it: the system works on its own list in {@link #begin()}. */
    private static final class NoEntities {
    }

    private final Time time;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final Collision collision;
    private final HealthSystem health;
    private final Decals decals;
    private final Map<String, EntityPool> pools = new HashMap<>();
    private final Map<String, DecalStyle> styles = new HashMap<>();
    private final Set<String> warned = new HashSet<>();
    private final IntArray found = new IntArray();
    private final RayHit rayHit = new RayHit();

    private int count;
    private int[] entity = new int[0];
    private float[] px = new float[0];
    private float[] py = new float[0];
    private float[] pz = new float[0];
    private float[] dirX = new float[0];
    private float[] dirZ = new float[0];
    private float[] speed = new float[0];
    private float[] left = new float[0];
    private float[] radius = new float[0];
    private float[] knockback = new float[0];
    private int[] damage = new int[0];
    private int[] pierce = new int[0];
    private int[] team = new int[0];
    private int[] owner = new int[0];
    private int[] mask = new int[0];
    private boolean[] fresh = new boolean[0];
    private DecalStyle[] decal = new DecalStyle[0];
    private String[] effect = new String[0];
    private Particles particles;
    private String[] sound = new String[0];
    private Audio audio;
    private IntArray[] hits = new IntArray[0];

    /**
     * @param time for the fixed step's length
     * @param decals where impact decals go ({@code renderer.decals()}); null for none
     */
    public ProjectileSystem(World world, Time time, PrefabLibrary prefabs, EventBus events, Collision collision,
            HealthSystem health, Decals decals) {
        super(Phase.FIXED, world.family(NoEntities.class));
        this.time = Objects.requireNonNull(time, "time");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        this.collision = Objects.requireNonNull(collision, "collision");
        this.health = Objects.requireNonNull(health, "health");
        this.decals = decals;
    }

    /** Names an impact decal style for {@link Weapon#impactDecal}. Returns this. */
    public ProjectileSystem decalStyle(String name, DecalStyle style) {
        styles.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(style, "style"));
        return this;
    }

    /**
     * Gives the particle pool ({@code context.particles()}, F3-031) for {@link Weapon#muzzleEffect} and
     * {@link Weapon#impactEffect}; null for none. Returns this.
     */
    public ProjectileSystem particles(Particles particles) {
        this.particles = particles;
        return this;
    }

    /**
     * Gives the audio ({@code context.audio()}, F3-032) for {@link Weapon#fireSound} and {@link Weapon#impactSound},
     * played where they happen; null for none. Returns this.
     */
    public ProjectileSystem audio(Audio audio) {
        this.audio = audio;
        return this;
    }

    /** Plays a weapon's fire sound at its muzzle, once a volley (called by {@link WeaponSystem}). */
    void fireSound(Weapon weapon, float x, float y, float z) {
        if (audio != null && weapon.fireSound != null && !weapon.fireSound.isEmpty()) {
            audio.playAt(weapon.fireSound, x, y, z);
        }
    }

    /** Creates pooled entities of a projectile prefab ahead of play, so firing creates none. */
    public void warm(String prefab, int count) {
        EntityPool pool = pool(prefab);
        int[] taken = new int[Math.max(0, count - pool.freeCount())];
        for (int i = 0; i < taken.length; i++) {
            taken[i] = pool.obtain(0f, -100f, 0f);
        }
        for (int e : taken) {
            pool.free(e);
        }
    }

    /** Projectiles in flight. */
    public int active() {
        return count;
    }

    /**
     * Fires one projectile of {@code weapon}'s values from (x, y, z) along (dirX, dirZ), for {@code owner} (its team
     * is the owner's; it never hits the owner). Returns the projectile's entity.
     *
     * @throws IllegalArgumentException for a zero direction or an empty projectile prefab
     */
    public int fire(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirZ) {
        float len = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (!(len > 0f)) {
            throw new IllegalArgumentException("fire needs a direction (was " + dirX + ", " + dirZ + ")");
        }
        if (weapon.projectile == null || weapon.projectile.isEmpty()) {
            throw new IllegalArgumentException("Weapon has no projectile prefab (entity " + owner + ")");
        }
        int e = pool(weapon.projectile).obtain(x, y, z);
        if (count == entity.length) {
            grow();
        }
        int i = count++;
        entity[i] = e;
        px[i] = x;
        py[i] = y;
        pz[i] = z;
        this.dirX[i] = dirX / len;
        this.dirZ[i] = dirZ / len;
        speed[i] = Math.max(0f, weapon.speed);
        left[i] = Math.max(0f, weapon.range);
        radius[i] = Math.max(0f, weapon.radius);
        knockback[i] = weapon.knockback;
        damage[i] = weapon.damage;
        pierce[i] = Math.max(0, weapon.pierce);
        team[i] = teamOf(owner);
        this.owner[i] = owner;
        mask[i] = weapon.mask;
        fresh[i] = true;
        decal[i] = style(weapon.impactDecal);
        effect[i] = particles == null || weapon.impactEffect == null || weapon.impactEffect.isEmpty() ? null
                : weapon.impactEffect;
        sound[i] = audio == null || weapon.impactSound == null || weapon.impactSound.isEmpty() ? null
                : weapon.impactSound;
        hits[i].clear();
        if (particles != null && weapon.muzzleEffect != null && !weapon.muzzleEffect.isEmpty()) {
            particles.burst(weapon.muzzleEffect, x, y, z, this.dirX[i], 0f, this.dirZ[i]);
        }
        return e;
    }

    @Override
    protected void begin() {
        float delta = time.fixedDelta();
        for (int i = count - 1; i >= 0; i--) {
            if (!world().isAlive(entity[i])) {
                remove(i);
                continue;
            }
            if (step(i, delta)) {
                Despawn.despawn(world(), entity[i]);
                remove(i);
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        // no entity has NoEntities; the work is in begin()
    }

    /** Moves projectile i one step; returns whether it ended. */
    private boolean step(int i, float delta) {
        float distance = Math.min(speed[i] * delta, left[i]);
        int pieces = Math.max(1, (int) Math.ceil(distance / MAX_PIECE));
        float piece = distance / pieces;
        float ux = dirX[i];
        float uz = dirZ[i];
        boolean ended = false;
        for (int p = 0; p < pieces && !ended; p++) {
            float nx = px[i] + ux * piece;
            float nz = pz[i] + uz * piece;
            collision.overlapCircle(nx, nz, radius[i], py[i], mask[i], found);
            int wall = World.NONE;
            for (int k = 0; k < found.size && !ended; k++) {
                int e = found.get(k);
                if (e == owner[i]) {
                    continue;
                }
                Health h = world().get(e, Health.class);
                if (h != null && world().has(e, Hurtbox.class)) {
                    if (h.dead || teamOf(e) == team[i] || hits[i].contains(e) || health.isInvulnerable(e)) {
                        continue;
                    }
                    hits[i].add(e);
                    health.damage(e, damage[i], owner[i], ux * knockback[i], 0f, uz * knockback[i]);
                    events.queue(new ProjectileImpact(entity[i], e, nx, py[i], nz, -ux, -uz));
                    if (effect[i] != null) {
                        particles.burst(effect[i], nx, py[i], nz, -ux, 0f, -uz);
                    }
                    if (sound[i] != null) {
                        audio.playAt(sound[i], nx, py[i], nz);
                    }
                    if (pierce[i] == 0) {
                        px[i] = nx;
                        pz[i] = nz;
                        ended = true;
                    } else {
                        pierce[i]--;
                    }
                } else if (wall == World.NONE && h == null && !world().has(e, Mover.class) && !isTrigger(e)) {
                    wall = e;
                }
            }
            if (ended) {
                break;
            }
            if (wall != World.NONE) {
                impact(i, wall, piece);
                return true;
            }
            px[i] = nx;
            pz[i] = nz;
        }
        left[i] -= distance;
        Transform t = world().get(entity[i], Transform.class);
        if (t != null) {
            if (fresh[i]) {
                fresh[i] = false;
                t.setRotation(MathUtils.atan2(ux, uz) * MathUtils.radiansToDegrees, 0f, 0f);
            }
            t.position.set(px[i], py[i], pz[i]);
        }
        return ended || left[i] <= 1e-4f;
    }

    /** Ends projectile i at a wall met within the next {@code piece} metres: decal and event at its surface. */
    private void impact(int i, int wall, float piece) {
        float ux = dirX[i];
        float uz = dirZ[i];
        float r = radius[i];
        float cx;
        float cz;
        float nx;
        float nz;
        if (collision.circleCast(px[i], pz[i], ux, uz, piece + r, r, py[i], mask[i], rayHit)
                && rayHit.entity == wall) {
            cx = rayHit.x;
            cz = rayHit.z;
            nx = rayHit.normalX;
            nz = rayHit.normalZ;
        } else {
            cx = px[i] + ux * piece;
            cz = pz[i] + uz * piece;
            nx = -ux;
            nz = -uz;
        }
        float sx = cx - nx * r;   // the surface point, one radius from the circle's centre
        float sz = cz - nz * r;
        if (decals != null && decal[i] != null) {
            decals.spawn(decal[i], sx, py[i], sz, nx, 0f, nz, MathUtils.random(360f));
        }
        events.queue(new ProjectileImpact(entity[i], wall, sx, py[i], sz, nx, nz));
        if (effect[i] != null) {
            particles.burst(effect[i], sx, py[i], sz, nx, 0f, nz);
        }
        if (sound[i] != null) {
            audio.playAt(sound[i], sx, py[i], sz);
        }
    }

    private boolean isTrigger(int e) {
        Collider c = world().get(e, Collider.class);
        return c != null && c.trigger;
    }

    private int teamOf(int e) {
        Team t = world().isAlive(e) ? world().get(e, Team.class) : null;
        return t == null ? 0 : t.id;
    }

    private EntityPool pool(String prefab) {
        EntityPool pool = pools.get(prefab);
        if (pool == null) {
            pool = EntityPool.ofPrefab(world(), prefabs, prefab, 0);
            pools.put(prefab, pool);
        }
        return pool;
    }

    private DecalStyle style(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        DecalStyle s = styles.get(name);
        if (s == null && warned.add(name)) {
            LOG.warn("Unknown impact decal style \"" + name + "\"; known: " + styles.keySet()
                    + " (ProjectileSystem.decalStyle)");
        }
        return s;
    }

    private void remove(int i) {
        int last = --count;
        IntArray spare = hits[i];
        entity[i] = entity[last];
        px[i] = px[last];
        py[i] = py[last];
        pz[i] = pz[last];
        dirX[i] = dirX[last];
        dirZ[i] = dirZ[last];
        speed[i] = speed[last];
        left[i] = left[last];
        radius[i] = radius[last];
        knockback[i] = knockback[last];
        damage[i] = damage[last];
        pierce[i] = pierce[last];
        team[i] = team[last];
        owner[i] = owner[last];
        mask[i] = mask[last];
        fresh[i] = fresh[last];
        decal[i] = decal[last];
        effect[i] = effect[last];
        sound[i] = sound[last];
        hits[i] = hits[last];
        hits[last] = spare;
        decal[last] = null;
        effect[last] = null;
        sound[last] = null;
    }

    private void grow() {
        int n = Math.max(16, entity.length * 2);
        entity = Arrays.copyOf(entity, n);
        px = Arrays.copyOf(px, n);
        py = Arrays.copyOf(py, n);
        pz = Arrays.copyOf(pz, n);
        dirX = Arrays.copyOf(dirX, n);
        dirZ = Arrays.copyOf(dirZ, n);
        speed = Arrays.copyOf(speed, n);
        left = Arrays.copyOf(left, n);
        radius = Arrays.copyOf(radius, n);
        knockback = Arrays.copyOf(knockback, n);
        damage = Arrays.copyOf(damage, n);
        pierce = Arrays.copyOf(pierce, n);
        team = Arrays.copyOf(team, n);
        owner = Arrays.copyOf(owner, n);
        mask = Arrays.copyOf(mask, n);
        fresh = Arrays.copyOf(fresh, n);
        decal = Arrays.copyOf(decal, n);
        effect = Arrays.copyOf(effect, n);
        sound = Arrays.copyOf(sound, n);
        int old = hits.length;
        hits = Arrays.copyOf(hits, n);
        for (int k = old; k < n; k++) {
            hits[k] = new IntArray(4);
        }
    }
}
