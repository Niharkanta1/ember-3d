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
 * from it. Add it before the {@code ProjectileSystem}.
 */
@PublicApi
public final class WeaponSystem extends EntitySystem {

    private final ProjectileSystem projectiles;
    private final Vector3 position = new Vector3();
    private final Vector3 forward = new Vector3();

    public WeaponSystem(World world, ProjectileSystem projectiles) {
        super(Phase.FIXED, world.family(Weapon.class, Transform.class));
        this.projectiles = Objects.requireNonNull(projectiles, "projectiles");
    }

    @Override
    protected void process(int entity, float delta) {
        Weapon w = world().get(entity, Weapon.class);
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {   // AI or input hands its aim over through kit.common (F3-030)
            w.firing = intent.firing;
            w.aimX = intent.aimX;
            w.aimZ = intent.aimZ;
        }
        if (w.cooldownLeft > 0f) {
            w.cooldownLeft = Math.max(0f, w.cooldownLeft - delta);
        }
        if (w.burstLeft > 0) {
            w.burstTimer -= delta;
            if (w.burstTimer <= 1e-6f) {
                shoot(entity, w);
                w.burstLeft--;
                w.burstTimer += Math.max(0f, w.burstInterval);
            }
            return;
        }
        if (w.firing && w.cooldownLeft <= 1e-6f && w.rate > 0f) {
            w.cooldownLeft = 1f / w.rate;
            shoot(entity, w);
            w.burstLeft = Math.max(1, w.burst) - 1;
            w.burstTimer = Math.max(0f, w.burstInterval);
        }
    }

    private void shoot(int entity, Weapon w) {
        world().transforms().getWorldPosition(entity, position);
        float ax = w.aimX;
        float az = w.aimZ;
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
            if (w.spread > 0f) {
                angle += MathUtils.random(-w.spread, w.spread);
            }
            projectiles.fire(w, entity, mx, y, mz, MathUtils.sinDeg(angle), MathUtils.cosDeg(angle));
        }
        projectiles.fireSound(w, mx, y, mz);
        w.spinAngle = (w.spinAngle + w.spin) % 360f;
        w.shots++;
    }
}
