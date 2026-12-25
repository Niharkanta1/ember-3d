package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Fires {@link Weapon}s at the fixed step (F3-029). While {@code firing} and the cooldown is over, a volley starts
 * ({@code 1 / rate} of cooldown); it fires {@code burst} shots {@code burstInterval} apart, even if {@code firing}
 * is released. Each shot fires {@code count} projectiles over {@code arc} from the muzzle through the
 * {@link ProjectileSystem}; the aim is read per shot. An entity with an {@code Intent} (kit.common) fires and aims
 * from it. {@link #fireAt} fires up and down, from a gun to a point. Add it before the {@code ProjectileSystem}.
 * {@link Weapon#hitscan} weapons hit in the same step; {@link Ammo} and {@link Recoil} are looked after here (F3-129).
 */
@PublicApi
public final class WeaponSystem extends EntitySystem {

    private final ProjectileSystem projectiles;
    private final Vector3 position = new Vector3();
    private final Vector3 forward = new Vector3();
    private final Vector3 way = new Vector3();

    public WeaponSystem(World world, ProjectileSystem projectiles) {
        super(Phase.FIXED, world.family(Weapon.class, Transform.class));
        this.projectiles = Objects.requireNonNull(projectiles, "projectiles");
    }

    /**
     * Fires a shooter's weapon from {@code gun} at {@code point}, on any height, as soon as the next fixed step finds
     * its cooldown over (F3-084): call it every frame while the trigger is held. Arc, spread and spin turn around the
     * vertical as ever; {@link Weapon#muzzleDistance} and {@link Weapon#muzzleHeight} are not used. The later shots of
     * a burst start beside the shooter as the last call said and fly its way.
     *
     * @throws IllegalArgumentException if the shooter has no {@link Weapon} or the gun is at the point
     */
    public void fireAt(int shooter, Vector3 gun, Vector3 point) {
        Weapon w = world().isAlive(shooter) ? world().get(shooter, Weapon.class) : null;
        if (w == null) {
            throw new IllegalArgumentException("fireAt: entity " + shooter + " has no Weapon");
        }
        forward.set(point).sub(gun);
        float length = forward.len();
        if (!(length > 0f)) {
            throw new IllegalArgumentException("fireAt: the gun is at the point aimed at, " + point);
        }
        world().transforms().getWorldPosition(shooter, position);
        w.gunX = gun.x - position.x;
        w.gunY = gun.y - position.y;
        w.gunZ = gun.z - position.z;
        w.wayX = forward.x / length;
        w.wayY = forward.y / length;
        w.wayZ = forward.z / length;
        w.pointX = point.x;
        w.pointY = point.y;
        w.pointZ = point.z;
        w.asked = true;
    }

    @Override
    protected void process(int entity, float delta) {
        Weapon w = world().get(entity, Weapon.class);
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {   // AI or input hands its aim over through kit.common (F3-030)
            w.firing = intent.firing;
            w.aimX = intent.aimX;
            w.aimZ = intent.aimZ;
            w.aimY = intent.aimY;
        }
        if (w.cooldownLeft > 0f) {
            w.cooldownLeft = Math.max(0f, w.cooldownLeft - delta);
        }
        Recoil recoil = world().get(entity, Recoil.class);
        if (recoil != null) {
            recoil.spread = Math.max(0f, recoil.spread - Math.max(0f, recoil.recovery) * delta);
        }
        Ammo ammo = world().get(entity, Ammo.class);
        boolean trigger = w.firing || w.asked;
        ReloadSteps steps = ammo == null ? null : world().get(entity, ReloadSteps.class);
        if (steps != null) {
            step(entity, ammo, steps, trigger, delta);
        } else if (ammo != null) {
            reload(entity, ammo, trigger, delta);
        }
        if (w.burstLeft > 0) {
            w.burstTimer -= delta;
            if (w.burstTimer <= 1e-6f) {
                if (!takes(entity, ammo, steps)) {
                    w.burstLeft = 0;
                    return;
                }
                shoot(entity, w, recoil);
                w.burstLeft--;
                w.burstTimer += Math.max(0f, w.burstInterval);
            }
            return;
        }
        boolean asked = w.asked;
        w.asked = false;
        if (trigger && w.cooldownLeft <= 1e-6f && w.rate > 0f && takes(entity, ammo, steps)) {
            w.aimed = asked;
            if (asked) {
                keepToPoint(entity, w);
            }
            w.cooldownLeft = 1f / w.rate;
            shoot(entity, w, recoil);
            w.burstLeft = Math.max(1, w.burst) - 1;
            w.burstTimer = Math.max(0f, w.burstInterval);
        }
    }

    /** The shooter has moved since {@link #fireAt}: the shot still goes to the point (F3-161). */
    private void keepToPoint(int entity, Weapon w) {
        world().transforms().getWorldPosition(entity, position);
        forward.set(w.pointX, w.pointY, w.pointZ).sub(position).sub(w.gunX, w.gunY, w.gunZ);
        float length = forward.len();
        if (length > 0.01f && forward.x * w.wayX + forward.y * w.wayY + forward.z * w.wayZ > 0.7f * length) {
            w.wayX = forward.x / length;
            w.wayY = forward.y / length;
            w.wayZ = forward.z / length;
        }
    }

    /** Whether there is a round for a shot; takes it. */
    private boolean takes(int entity, Ammo ammo, ReloadSteps steps) {
        if (ammo == null) {
            return true;
        }
        if (ammo.began && !ammo.singly) {
            return false;
        }
        if (steps != null && steps.uncocked) {
            ammo.reload |= ammo.auto && ammo.loaded > 0;
        } else if (ammo.loaded > 0) {
            ammo.loaded--;
            if (ammo.began) {   // rounds put in one by one: the shot stops it
                stop(ammo);
            }
            return true;
        }
        if (!ammo.toldEmpty) {
            ammo.toldEmpty = true;
            projectiles.tell(new MagazineEmpty(entity));
        }
        if (ammo.auto && (ammo.canReload() || steps != null && steps.next(ammo) != ReloadSteps.Step.NONE)) {
            ammo.reload = true;
        }
        return false;
    }

    private void reload(int entity, Ammo ammo, boolean trigger, float delta) {
        if (!trigger) {
            ammo.toldEmpty = false;
        }
        if (!ammo.reload || !ammo.canReload()) {
            stop(ammo);
            return;
        }
        if (!ammo.began) {
            ammo.began = true;
            ammo.reloadLeft = Math.max(0f, ammo.reloadSeconds);
            projectiles.tell(new Reloading(entity, ammo.reloadLeft));
        }
        ammo.reloadLeft -= delta;
        if (ammo.reloadLeft > 1e-6f) {
            return;
        }
        int rounds = ammo.singly ? 1 : ammo.magazine - ammo.loaded;
        if (ammo.reserve >= 0) {
            rounds = Math.min(rounds, ammo.reserve);
            ammo.reserve -= rounds;
        }
        ammo.loaded += rounds;
        projectiles.tell(new Reloaded(entity, rounds));
        if (ammo.singly && ammo.canReload()) {
            ammo.reloadLeft = Math.max(0f, ammo.reloadSeconds);
        } else {
            stop(ammo);
        }
    }

    /** Reloading in steps (F3-163). */
    private void step(int entity, Ammo ammo, ReloadSteps s, boolean trigger, float delta) {
        if (!trigger) {
            ammo.toldEmpty = false;
        }
        ReloadSteps.Step next = s.next(ammo);
        if (!ammo.reload || next == ReloadSteps.Step.NONE) {
            stop(ammo);
            s.step = ReloadSteps.Step.NONE;
            s.left = 0f;
            return;
        }
        if (!ammo.began) {
            ammo.began = true;
            float seconds = left(ammo, s, next);
            projectiles.tell(new Reloading(entity, seconds));
        }
        if (s.step != next) {
            s.step = next;
            s.left = s.seconds(next);
            projectiles.tell(new ReloadStep(entity, next, s.left));
        }
        s.left -= delta;
        if (s.left <= 1e-6f) {
            done(entity, ammo, s);
        }
        ammo.reloadLeft = ammo.began ? s.left + left(ammo, s, s.step) - s.seconds(s.step) : 0f;
    }

    /** The seconds from the beginning of a step to the end of reloading. */
    private static float left(Ammo ammo, ReloadSteps s, ReloadSteps.Step from) {
        boolean bolt = s.uncocked || ammo.loaded == 0;
        return switch (from) {
            case OUT -> s.outSeconds + s.inSeconds + (bolt ? s.boltSeconds : 0f);
            case IN -> s.inSeconds + (bolt ? s.boltSeconds : 0f);
            case BOLT -> s.boltSeconds;
            case NONE -> 0f;
        };
    }

    private void done(int entity, Ammo ammo, ReloadSteps s) {
        switch (s.step) {
            case OUT -> {
                int stays = s.uncocked ? 0 : Math.min(1, ammo.loaded);
                if (ammo.reserve >= 0) {
                    ammo.reserve += ammo.loaded - stays;
                }
                ammo.loaded = stays;
                s.uncocked = stays == 0;
                s.open = true;
            }
            case IN -> {
                int rounds = ammo.reserve >= 0 ? Math.min(ammo.magazine, ammo.reserve) : ammo.magazine;
                if (ammo.reserve >= 0) {
                    ammo.reserve -= rounds;
                }
                ammo.loaded += rounds;
                s.uncocked |= ammo.loaded == rounds;   // none was in the barrel
                s.open = false;
                projectiles.tell(new Reloaded(entity, rounds));
            }
            default -> s.uncocked = false;
        }
        if (s.next(ammo) == ReloadSteps.Step.NONE || s.step == ReloadSteps.Step.BOLT
                || s.step == ReloadSteps.Step.IN && !s.uncocked) {
            stop(ammo);
            s.step = ReloadSteps.Step.NONE;
            s.left = 0f;
        }
    }

    private static void stop(Ammo ammo) {
        ammo.reload = false;
        ammo.began = false;
        ammo.reloadLeft = 0f;
    }

    /** The way of a ray, turned by up to so many degrees to any side. */
    private void scan(int entity, Weapon w, float x, float y, float z, float angle, float up, float flat,
            float spread) {
        float pitch = MathUtils.atan2(up, flat) * MathUtils.radiansToDegrees;
        way.set(MathUtils.sinDeg(angle) * flat, up, MathUtils.cosDeg(angle) * flat);
        if (spread > 0f) {
            float off = (float) Math.tan(Math.toRadians(Math.min(80f, spread * (float) Math.sqrt(MathUtils.random()))));
            float round = MathUtils.random(360f);
            float side = off * MathUtils.cosDeg(round);
            float rise = off * MathUtils.sinDeg(round);
            way.nor();
            way.add(MathUtils.cosDeg(angle) * side - MathUtils.sinDeg(angle) * MathUtils.sinDeg(pitch) * rise,
                    MathUtils.cosDeg(pitch) * rise,
                    -MathUtils.sinDeg(angle) * side - MathUtils.cosDeg(angle) * MathUtils.sinDeg(pitch) * rise);
        }
        projectiles.scan(w, entity, x, y, z, way.x, way.y, way.z);
    }

    private void shoot(int entity, Weapon w, Recoil recoil) {
        float share = recoil != null && recoil.aimed ? recoil.aimedShare : 1f;
        float spread = Math.max(0f, w.spread) + (recoil == null ? 0f : recoil.spread * share);
        world().transforms().getWorldPosition(entity, position);
        float ax = w.aimed ? w.wayX : w.aimX;
        float az = w.aimed ? w.wayZ : w.aimZ;
        if (ax == 0f && az == 0f) {
            world().get(entity, Transform.class).getForward(forward);
            ax = forward.x;
            az = forward.z;
            if (ax == 0f && az == 0f) {
                az = 1f;
            }
        }
        float aim = MathUtils.atan2(ax, az) * MathUtils.radiansToDegrees + w.spinAngle;
        float len = (float) Math.sqrt(ax * ax + az * az);
        float mx = position.x + ax / len * w.muzzleDistance;
        float mz = position.z + az / len * w.muzzleDistance;
        float y = position.y + w.muzzleHeight;
        float up = 0f;
        float flat = 1f;
        if (!w.aimed && w.aimY != 0f && (w.aimX != 0f || w.aimZ != 0f)) {
            float whole = (float) Math.sqrt(len * len + w.aimY * w.aimY);
            up = w.aimY / whole;
            flat = len / whole;
        }
        if (w.aimed) {
            mx = position.x + w.gunX;
            y = position.y + w.gunY;
            mz = position.z + w.gunZ;
            up = w.wayY;
            flat = (float) Math.sqrt(w.wayX * w.wayX + w.wayZ * w.wayZ);
        }
        int count = Math.max(1, w.count);
        for (int i = 0; i < count; i++) {
            float offset;
            if (count == 1) {
                offset = 0f;
            } else if (w.arc >= 360f) {
                offset = 360f * i / count;
            } else {
                offset = -w.arc * 0.5f + w.arc * i / (count - 1);
            }
            float angle = aim + offset;
            if (w.hitscan) {
                scan(entity, w, mx, y, mz, angle, up, flat, spread);
                continue;
            }
            if (spread > 0f) {
                angle += MathUtils.random(-spread, spread);
            }
            projectiles.fire(w, entity, mx, y, mz, MathUtils.sinDeg(angle) * flat, up,
                    MathUtils.cosDeg(angle) * flat);
        }
        projectiles.fireSound(w, entity, mx, y, mz);
        w.spinAngle = (w.spinAngle + w.spin) % 360f;
        w.shots++;
        if (recoil != null) {
            recoil.spread = Math.min(Math.max(0f, recoil.maxSpread), recoil.spread + recoil.spreadPerShot);
            projectiles.tell(new Recoiled(entity, recoil.up * share,
                    MathUtils.random(-1f, 1f) * recoil.aside * share));
        }
    }
}
