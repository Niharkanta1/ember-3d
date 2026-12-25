package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.audio.Audio;
import dev.ember3d.collision.Collision;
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
import dev.ember3d.kit.common.Noise;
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
 * Pooled projectiles (F3-029), in space since F3-084. {@code fire} takes an entity from the pool of the weapon's
 * projectile prefab (an instanced model, normally) and remembers the shot; every fixed step each projectile asks its
 * {@link ShotQueries} what is on the whole way of the step, so that no speed takes it through a wall:
 * <ul>
 *   <li>a <b>target</b> (an entity with {@link Hurtbox} and living {@link Health}, not the owner, of another
 *       {@link Team}, not hit before by this projectile) is damaged through {@link HealthSystem#damage} with knockback
 *       along the flight; an invulnerable one is passed through; after a hit the projectile goes on while it has
 *       pierce left;</li>
 *   <li>a <b>wall</b> (anything without {@link Health}) ends it at its surface, with the weapon's impact decal facing
 *       out of it, unless it can move and would leave the decal behind.</li>
 * </ul>
 * What physics moves is pushed along the flight by {@link Weapon#push}.
 * A projectile also ends at its range; ending returns its entity to the pool. {@link ProjectileImpact} is queued at
 * every hit and wall. The projectiles' values are kept here, not in components: a pooled entity's components are
 * attached only after the system that obtained it. Add it after the {@link WeaponSystem} and before the
 * {@code CollisionSystem}.
 */
@PublicApi
public final class ProjectileSystem extends EntitySystem {

    /** The longest piece a projectile on {@code ember.collision} moves between overlap tests, metres. */
    public static final float MAX_PIECE = 0.25f;

    private static final Log LOG = Log.get("combat");

    /** No entity has it: the system works on its own list in {@link #begin()}. */
    private static final class NoEntities {
    }

    private final Time time;
    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final ShotQueries shots;
    private final HealthSystem health;
    private final Decals decals;
    private final Map<String, EntityPool> pools = new HashMap<>();
    private final Map<String, DecalStyle> styles = new HashMap<>();
    private final Set<String> warned = new HashSet<>();
    private final ShotHit hit = new ShotHit();
    private final Vector3 from = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 impulse = new Vector3();
    private final Vector3 stands = new Vector3();
    /** What the projectile of this step flies through: its owner, what it hit before and whom it cannot hurt. */
    private final IntArray passed = new IntArray();

    private int count;
    private int[] entity = new int[0];
    private float[] px = new float[0];
    private float[] py = new float[0];
    private float[] pz = new float[0];
    private float[] dirX = new float[0];
    private float[] dirY = new float[0];
    private float[] dirZ = new float[0];
    private float[] gravity = new float[0];
    private float[] push = new float[0];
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
     * Projectiles on the plane of {@code ember.collision}, for games without physics: colliders are hit where their
     * heights reach, and there is no ground to hit.
     *
     * @param time for the fixed step's length
     * @param decals where impact decals go ({@code renderer.decals()}); null for none
     */
    public ProjectileSystem(World world, Time time, PrefabLibrary prefabs, EventBus events, Collision collision,
            HealthSystem health, Decals decals) {
        this(world, time, prefabs, events, new CollisionShots(world, collision), health, decals);
    }

    /**
     * Projectiles in space (F3-084), for example over {@code PhysicsShots} (kit-physics).
     *
     * @param time for the fixed step's length
     * @param shots what the projectiles can hit
     * @param decals where impact decals go ({@code renderer.decals()}); null for none
     */
    public ProjectileSystem(World world, Time time, PrefabLibrary prefabs, EventBus events, ShotQueries shots,
            HealthSystem health, Decals decals) {
        super(Phase.FIXED, world.family(NoEntities.class));
        this.time = Objects.requireNonNull(time, "time");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        this.shots = Objects.requireNonNull(shots, "shots");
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

    /** Plays a weapon's fire sound at its muzzle and lets enemies hear it (called by {@link WeaponSystem}). */
    void fireSound(Weapon weapon, int owner, float x, float y, float z) {
        if (weapon.loudness > 0f) {
            events.publish(new Noise(x, y, z, weapon.loudness, owner));
        }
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

    /** Fires level, along (dirX, dirZ): {@link #fire(Weapon, int, float, float, float, float, float, float)}. */
    public int fire(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirZ) {
        return fire(weapon, owner, x, y, z, dirX, 0f, dirZ);
    }

    /**
     * Fires one projectile of {@code weapon}'s values from (x, y, z) along (dirX, dirY, dirZ), for {@code owner} (its
     * team is the owner's; it never hits the owner). Returns the projectile's entity.
     *
     * @throws IllegalArgumentException for a zero direction or an empty projectile prefab
     */
    public int fire(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirY, float dirZ) {
        float len = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (!(len > 0f)) {
            throw new IllegalArgumentException("fire needs a direction (was " + dirX + ", " + dirY + ", " + dirZ
                    + ")");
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
        this.dirY[i] = dirY / len;
        this.dirZ[i] = dirZ / len;
        gravity[i] = weapon.gravity;
        push[i] = weapon.push;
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
            particles.burst(weapon.muzzleEffect, x, y, z, this.dirX[i], this.dirY[i],
                    this.dirZ[i]);
        }
        return e;
    }

    /**
     * Shoots one ray of a {@link Weapon#hitscan} weapon (F3-129): what it meets is hurt now, by the rules of
     * {@link #fire(Weapon, int, float, float, float, float, float, float)}.
     */
    void scan(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirY, float dirZ) {
        way.set(dirX, dirY, dirZ).nor();
        from.set(x, y, z);
        float range = Math.max(0f, weapon.range);
        int team = teamOf(owner);
        int through = Math.max(0, weapon.pierce);
        passed.clear();
        passed.add(owner);
        if (particles != null && weapon.muzzleEffect != null && !weapon.muzzleEffect.isEmpty()) {
            particles.burst(weapon.muzzleEffect, x, y, z, way.x, way.y, way.z);
        }
        while (weapon.radius > 0f ? shots.sphereCast(from, weapon.radius, way, range, weapon.mask, passed, hit)
                : shots.raycast(from, way, range, weapon.mask, passed, hit)) {
            int e = hit.entity;
            Vector3 at = hit.point;
            Health h = world().get(e, Health.class);
            if (h == null) {
                Vector3 n = hit.normal;
                DecalStyle style = decals == null ? null : style(weapon.impactDecal);
                if (style != null && !shots.moves(e)) {
                    decals.spawn(style, at.x, at.y, at.z, n.x, n.y, n.z, MathUtils.random(360f));
                }
                struck(weapon, owner, e, 0, "", n.x, n.y, n.z);
                return;
            }
            passed.add(e);
            if (!world().has(e, Hurtbox.class) || h.dead || teamOf(e) == team || health.isInvulnerable(e)) {
                continue;
            }
            int part = -1;
            HitParts parts = world().get(e, HitParts.class);
            if (parts != null) {
                part = parts.at(at.y - world().transforms().getWorldPosition(e, stands).y);
            }
            float share = falloff(weapon, hit.distance) * (part < 0 ? 1f : Math.max(0f, parts.factors[part]));
            if (parts != null && at.y - stands.y < parts.coveredBelow) {
                share = 0f;
            }
            int damage = Math.round(weapon.damage * share);
            struck(weapon, owner, e, damage, part < 0 ? "" : parts.names[part], -way.x, -way.y, -way.z);
            if (damage > 0) {
                health.damage(e, damage, owner, way.x * weapon.knockback, 0f, way.z * weapon.knockback);
            }
            if (through-- == 0) {
                return;
            }
        }
        events.queue(new HitscanHit(owner, World.NONE, 0, "", x, y, z, x + way.x * range, y + way.y * range,
                z + way.z * range, -way.x, -way.y, -way.z));
    }

    static float falloff(Weapon w, float distance) {
        if (!(w.falloffEnd > 0f) || distance <= w.falloffStart) {
            return 1f;
        }
        float share = Math.max(0f, w.falloffDamage);
        return distance >= w.falloffEnd ? share
                : MathUtils.lerp(1f, share, (distance - w.falloffStart) / (w.falloffEnd - w.falloffStart));
    }

    /** The push, event, effect and sound of a ray at the place in {@link #hit}. */
    private void struck(Weapon w, int owner, int e, int damage, String part, float nx, float ny, float nz) {
        Vector3 at = hit.point;
        if (w.push != 0f) {   // before the damage, which may take the entity away
            shots.push(e, impulse.set(way).scl(w.push), at);
        }
        events.queue(new HitscanHit(owner, e, damage, part, from.x, from.y, from.z, at.x, at.y, at.z, nx, ny, nz));
        if (particles != null && w.impactEffect != null && !w.impactEffect.isEmpty()) {
            particles.burst(w.impactEffect, at.x, at.y, at.z, nx, ny, nz);
        }
        if (audio != null && w.impactSound != null && !w.impactSound.isEmpty()) {
            audio.playAt(w.impactSound, at.x, at.y, at.z);
        }
    }

    void tell(Object event) {
        events.queue(event);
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
        pull(i, delta * 0.5f);
        float distance = Math.min(speed[i] * delta, left[i]);
        from.set(px[i], py[i], pz[i]);
        way.set(dirX[i], dirY[i], dirZ[i]);
        passed.clear();
        passed.add(owner[i]);
        passed.addAll(hits[i]);
        while (radius[i] > 0f ? shots.sphereCast(from, radius[i], way, distance, mask[i], passed, hit)
                : shots.raycast(from, way, distance, mask[i], passed, hit)) {
            int e = hit.entity;
            Health h = world().get(e, Health.class);
            if (h == null) {
                wall(i, e);
                return true;
            }
            passed.add(e);
            if (!world().has(e, Hurtbox.class) || h.dead || teamOf(e) == team[i] || health.isInvulnerable(e)) {
                continue;
            }
            hits[i].add(e);
            target(i, e);
            if (pierce[i] == 0) {
                return true;
            }
            pierce[i]--;
        }
        px[i] += way.x * distance;
        py[i] += way.y * distance;
        pz[i] += way.z * distance;
        left[i] -= distance;
        pull(i, delta * 0.5f);
        Transform t = world().get(entity[i], Transform.class);
        if (t != null) {
            if (fresh[i] || gravity[i] != 0f) {
                fresh[i] = false;
                float pitch = dirY[i] == 0f ? 0f
                        : -MathUtils.radiansToDegrees * (float) Math.asin(MathUtils.clamp(dirY[i], -1f, 1f));
                t.setRotation(MathUtils.atan2(dirX[i], dirZ[i]) * MathUtils.radiansToDegrees, pitch, 0f);
            }
            t.position.set(px[i], py[i], pz[i]);
        }
        return left[i] <= 1e-4f;
    }

    /** Gravity over some seconds; half of a step's before the move and half after it keep to the true curve. */
    private void pull(int i, float seconds) {
        if (gravity[i] == 0f) {
            return;
        }
        float x = dirX[i] * speed[i];
        float y = dirY[i] * speed[i] - gravity[i] * seconds;
        float z = dirZ[i] * speed[i];
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length > 1e-6f) {
            dirX[i] = x / length;
            dirY[i] = y / length;
            dirZ[i] = z / length;
        }
        speed[i] = length;
    }

    /** Hurts and pushes a target at the place in {@link #hit}. */
    private void target(int i, int e) {
        Vector3 at = hit.point;
        push(i, e);   // before the damage, which may take the entity away
        health.damage(e, damage[i], owner[i], way.x * knockback[i], 0f, way.z * knockback[i]);
        events.queue(new ProjectileImpact(entity[i], e, at.x, at.y, at.z, -way.x, -way.y, -way.z));
        if (effect[i] != null) {
            particles.burst(effect[i], at.x, at.y, at.z, -way.x, -way.y, -way.z);
        }
        if (sound[i] != null) {
            audio.playAt(sound[i], at.x, at.y, at.z);
        }
    }

    /** Ends projectile i at the surface in {@link #hit}: a decal where it would stay, a push and the event. */
    private void wall(int i, int e) {
        Vector3 at = hit.point;
        Vector3 n = hit.normal;
        if (decals != null && decal[i] != null && !shots.moves(e)) {
            decals.spawn(decal[i], at.x, at.y, at.z, n.x, n.y, n.z, MathUtils.random(360f));
        }
        push(i, e);
        events.queue(new ProjectileImpact(entity[i], e, at.x, at.y, at.z, n.x, n.y, n.z));
        if (effect[i] != null) {
            particles.burst(effect[i], at.x, at.y, at.z, n.x, n.y, n.z);
        }
        if (sound[i] != null) {
            audio.playAt(sound[i], at.x, at.y, at.z);
        }
    }

    private void push(int i, int e) {
        if (push[i] != 0f) {
            shots.push(e, impulse.set(way).scl(push[i]), hit.point);
        }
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
        dirY[i] = dirY[last];
        dirZ[i] = dirZ[last];
        gravity[i] = gravity[last];
        push[i] = push[last];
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
        dirY = Arrays.copyOf(dirY, n);
        dirZ = Arrays.copyOf(dirZ, n);
        gravity = Arrays.copyOf(gravity, n);
        push = Arrays.copyOf(push, n);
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
