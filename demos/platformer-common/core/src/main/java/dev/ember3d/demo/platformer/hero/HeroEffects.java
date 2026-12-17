package dev.ember3d.demo.platformer.hero;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.Jumped;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.kit.character.LedgeGrabbed;
import dev.ember3d.particles.ParticleEffect;

/** Dust and sounds of the hero's steps, jumps and landings. The moments of the steps are in the clip file. */
public final class HeroEffects {

    private static final String DUST = "hero.dust";
    private static final String PUFF = "hero.puff";
    private static final String STEP_EVENT = "step";
    /** Landings slower than this, in metres per second, make no sound. */
    private static final float SOFT_LANDING = 4f;

    private final EngineContext context;
    private final World world;
    private int hero = World.NONE;

    public HeroEffects(EngineContext context, World world) {
        this.context = context;
        this.world = world;
        context.particles().define(DUST, dust(4, 0.8f, 0.35f));
        context.particles().define(PUFF, dust(24, 3f, 0.6f));
        context.events().on(AnimationEvent.class, this::passed);
        context.events().on(Jumped.class, e -> {
            if (e.entity() == hero) {
                burstAtFeet();
                context.audio().playVaried("sfx.jump", 0.08f);
            }
        });
        context.events().on(Landed.class, e -> {
            if (e.entity() == hero && e.speed() > SOFT_LANDING) {
                burstAtFeet();
                context.audio().playVaried("sfx.land", 0.1f);
            }
        });
        context.events().on(LedgeGrabbed.class, e -> {
            if (e.entity() == hero) {
                context.audio().playVaried("sfx.step", 0.1f);
            }
        });
    }

    private static ParticleEffect dust(int count, float speed, float size) {
        ParticleEffect effect = new ParticleEffect()
                .setColors(new Color(0.85f, 0.8f, 0.7f, 0.5f), new Color(0.85f, 0.8f, 0.7f, 0f))
                .setSizes(0.1f, size).setSpeed(0.2f, speed).setLifetime(0.25f, 0.5f);
        effect.additive = false;
        effect.count = count;
        effect.spread = 80f;
        return effect;
    }

    /** The hero there is now, or {@link World#NONE}. */
    public void setHero(int hero) {
        this.hero = hero;
    }

    /** The cloud the hero vanishes in and comes out of; {@code feet} is its place. */
    public void puff(Vector3 feet) {
        context.particles().burst(PUFF, feet.x, feet.y + 0.8f, feet.z, 0f, 1f, 0f);
    }

    private void passed(AnimationEvent event) {
        if (event.entity() == hero && event.name().equals(STEP_EVENT)) {
            burstAtFeet();
            context.audio().playVaried("sfx.step", 0.15f);
        }
    }

    private void burstAtFeet() {
        Vector3 feet = world.get(hero, Transform.class).position;
        context.particles().burst(DUST, feet.x, feet.y + 0.05f, feet.z, 0f, 1f, 0f);
    }
}
