package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.audio.SoundEmitter;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.core.Phase;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.Wheel;
import dev.ember3d.particles.Particles;

/** What one hears and sees of the cars' work: engines by their revs, tyres that slide, and their smoke. */
final class CarNoise extends EntitySystem {

    /** Farther cars are silent, so that a phone does not play twelve loops. */
    private static final float HEARD = 45f;
    private static final float SLIDES = 0.25f;
    private static final float PUFFS = 0.05f;

    private final Particles particles;
    private final Vector3 ear;
    private final IntArray children = new IntArray();
    private final float loud;
    private float wait;
    private boolean puff;

    /** @param ear where the camera is; read, not kept as a copy */
    CarNoise(World world, Particles particles, Vector3 ear, float loud) {
        super(Phase.UPDATE, world.family(Vehicle.class, SoundEmitter.class, Transform.class));
        this.particles = particles;
        this.ear = ear;
        this.loud = loud;
    }

    @Override
    protected void begin() {
        wait -= 1f / 60f;
        puff = wait <= 0f;
        if (puff) {
            wait = PUFFS;
        }
    }

    @Override
    protected void process(int car, float delta) {
        Vehicle v = world().get(car, Vehicle.class);
        SoundEmitter engine = world().get(car, SoundEmitter.class);
        boolean near = world().get(car, Transform.class).position.dst2(ear) < HEARD * HEARD;
        engine.playing = near;
        float ease = Math.min(1f, 8f * delta);
        engine.pitch += (0.55f + 1.1f * v.revs - engine.pitch) * ease;
        engine.volume += ((0.25f + 0.35f * v.revs) * loud - engine.volume) * ease;
        children.clear();
        world().transforms().getChildren(car, children);
        for (int i = 0; i < children.size; i++) {
            int each = children.get(i);
            SoundEmitter tyres = world().get(each, SoundEmitter.class);
            if (tyres != null) {
                float wish = v.grounded > 0 && v.speed > 4f
                        ? MathUtils.clamp((v.sliding - SLIDES) * 1.2f, 0f, 0.7f) : 0f;
                tyres.volume += (wish * loud - tyres.volume) * ease;
                tyres.pitch = 0.85f + 0.3f * Math.min(1f, v.speed / v.topSpeed);
                tyres.playing = near && (wish > 0f || tyres.volume > 0.02f);
            }
            Wheel w = world().get(each, Wheel.class);
            if (puff && near && w != null && w.grounded && w.slip > 0.45f && v.speed > 6f) {
                particles.burst("effect.smoke", w.contact.x, w.contact.y + 0.1f, w.contact.z, 0f, 1f, 0f);
            }
        }
    }
}
