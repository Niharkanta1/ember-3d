package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * A weapon on a shooter (F3-029): what it fires (a projectile prefab and the projectile's values), how (rate, bursts,
 * patterns) and, written by gameplay, AI or the game's input wiring each frame, whether it fires and where it aims.
 * {@link WeaponSystem} fires it through the {@link ProjectileSystem}. Starting values are GD3-001's pistol.
 */
@PublicApi
public final class Weapon {

    // ---- the projectile ----
    /** The projectile's prefab id: a Transform and an instanced Model, without a collider. */
    public String projectile = "";
    /**
     * Hits at once, as far as {@link #range}, without a projectile (F3-129): {@link #projectile}, {@link #speed} and
     * {@link #gravity} are not used, and {@link #spread} also goes up and down. Each ray sends {@link HitscanHit}s.
     */
    public boolean hitscan;
    /**
     * Damage by distance, for {@link #hitscan}: all of it up to the start, {@link #falloffDamage} times as much from
     * the end on, and between them in between. With an end of 0 it is the same everywhere.
     */
    public float falloffStart;
    public float falloffEnd;
    public float falloffDamage = 1f;
    /** Metres per second. */
    public float speed = 18f;
    public int damage = 1;
    /** Metres, along the projectile's flight ({@code kit.character} applies it). */
    public float knockback = 0.5f;
    /** Metres flown before the projectile ends. */
    public float range = 20f;
    /** The projectile's radius for hits, metres; 0 on physics is a ray: the cheapest, and it catches on no edges. */
    public float radius = 0.1f;
    /** Pulls the projectile down, m/s²: a lobbed shot; 0 flies straight (F3-084). */
    public float gravity;
    /** The push at the place hit, along the flight, for what physics moves, in newton seconds (F3-084). */
    public float push;
    /** Extra targets the projectile passes through after its first hit. */
    public int pierce;
    /** The impact decal's style name, given to {@link ProjectileSystem#decalStyle}; empty for none. */
    public String impactDecal = "";
    /**
     * Particle effects (F3-031) defined with {@code Particles.define}, burst by the {@link ProjectileSystem} once it
     * has the pool ({@link ProjectileSystem#particles}): at the muzzle along each shot, and where a projectile hits
     * (off a wall along its normal, off a target back along the flight). Null or empty for none.
     */
    public String muzzleEffect;
    public String impactEffect;
    /**
     * Sounds (F3-032) played at a world position once the {@link ProjectileSystem} has the audio
     * ({@link ProjectileSystem#audio}): at the muzzle once a volley, and where a projectile hits. Null or empty for none.
     */
    public String fireSound;
    public String impactSound;
    /** How far enemies hear it fire, metres: each shot sends a {@code Noise} (F3-085); 0 is silent. */
    public float loudness;
    /** The collision layers the projectile meets. */
    public int mask = ~0;

    // ---- firing ----
    /** Volleys per second; 0 never fires. */
    public float rate = 6f;
    /** Shots per volley. */
    public int burst = 1;
    /** Seconds between the shots of a volley. */
    public float burstInterval = 0.08f;
    /** Projectiles per shot, spread evenly over {@link #arc}. */
    public int count = 1;
    /** Degrees the projectiles of one shot cover; 360 makes a ring. */
    public float arc;
    /** Degrees added to the aim at every shot (spirals). */
    public float spin;
    /** A random turn of up to this many degrees either way, per projectile. */
    public float spread;
    /** How far ahead of the shooter projectiles start, metres. */
    public float muzzleDistance = 0.6f;
    /** How high above the shooter projectiles fly, metres. */
    public float muzzleHeight = 1f;

    // ---- control ----
    /** Fires while true. */
    public boolean firing;
    /** The aim on the ground (x, z); zero aims along the shooter's facing. */
    public float aimX;
    public float aimZ;
    /** How far up it aims for the length of (aimX, aimZ); 0 is level (F3-130). */
    public float aimY;

    // ---- state, written by WeaponSystem ----
    /** Seconds before the next volley may start. */
    public float cooldownLeft;
    /** Shots fired so far (for muzzle flashes and sounds). */
    public int shots;

    /** {@link WeaponSystem#fireAt} asked for a shot; used up by the next fixed step. */
    boolean asked;
    /** The volley going on was asked for that way: from the gun, relative to the shooter, along the way. */
    boolean aimed;
    float gunX;
    float gunY;
    float gunZ;
    float wayX;
    float wayY;
    float wayZ;
    float pointX;
    float pointY;
    float pointZ;
    int burstLeft;
    float burstTimer;
    float spinAngle;
}
