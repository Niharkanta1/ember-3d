package dev.ember3d.kit.common;

import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;

/**
 * Turns on the hit flash of {@link HitFlash} entities when they are {@link Damaged} and off after its time
 * (F3-008; Ember2D F-026), in {@code UPDATE} on scaled time. It sets {@link HitFlash#strength} and, when the entity
 * has a {@link Model}, the model's {@link Model#flash} (F3-016): {@link HitFlash#color} at that strength.
 */
@PublicApi
public final class HitFlashSystem extends EntitySystem {

    public HitFlashSystem(World world, EventBus events) {
        super(Phase.UPDATE, world.family(HitFlash.class));
        events.on(Damaged.class, e -> {
            HitFlash flash = world.isAlive(e.target()) ? world.get(e.target(), HitFlash.class) : null;
            if (flash != null) {
                flash.left = flash.seconds;
                flash.strength = 1f;
                show(world, e.target(), flash);
            }
        });
    }

    @Override
    protected void process(int entity, float delta) {
        HitFlash flash = world().get(entity, HitFlash.class);
        if (flash.left <= 0f) {
            return;
        }
        flash.left -= delta;
        if (flash.left <= 0f) {
            flash.left = 0f;
            flash.strength = 0f;
            show(world(), entity, flash);
        }
    }

    private static void show(World world, int entity, HitFlash flash) {
        Model model = world.get(entity, Model.class);
        if (model != null) {
            model.flash.set(flash.color.r, flash.color.g, flash.color.b, flash.strength);
        }
    }
}
