package dev.ember3d.demo.rpg;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.render.Flicker;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.Material;
import dev.ember3d.scene3d.Level;

/** The sky by the hour; the lamps and the windows light up when it gets dark. */
final class Daylight {

    private static final float LAMP = 9f;
    private static final float PANES = 0.95f;
    private static final float TURN = 22f;

    private final World world;
    private final WorldClock clock;
    private final Material panes;
    private final Family lights;
    private final Family models;
    private final IntArray sails = new IntArray();
    private float angle;
    private float shown = -1f;

    Daylight(World world, EngineContext context, WorldClock clock, Level level) {
        this.world = world;
        this.clock = clock;
        panes = context.renderer().materials().get("material.panes");
        lights = world.family(PointLight.class);
        models = world.family(Transform.class, Model.class);
        clock.light(context.renderer().environment(), 5.5f, "env.dawn", 30f)
                .light(context.renderer().environment(), 7.5f, "env.day", 40f)
                .light(context.renderer().environment(), 18.5f, "env.dusk", 40f)
                .light(context.renderer().environment(), 20.5f, "env.night", 40f);
        IntArray all = models.entities();
        for (int i = 0; i < all.size; i++) {
            if ("model.sails".equals(world.get(all.get(i), Model.class).asset)) {
                sails.add(all.get(i));
            }
        }
    }

    /** How dark it is: 0 by day, 1 by night. */
    static float dark(float hour) {
        float evening = (hour - 18f) / 2f;
        float morning = (7f - hour) / 1.5f;
        return Math.max(0f, Math.min(1f, Math.max(evening, morning)));
    }

    void update(float delta) {
        angle = (angle + TURN * delta) % 360f;
        for (int i = 0; i < sails.size; i++) {
            world.get(sails.get(i), Transform.class).setRotation(0f, 0f, angle);
        }
        float dark = dark(clock.hour());
        if (Math.abs(dark - shown) < 0.01f) {
            return;
        }
        shown = dark;
        panes.set("emissionStrength", PANES * dark);
        IntArray all = lights.entities();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            if (!world.has(entity, Flicker.class)) {
                world.get(entity, PointLight.class).intensity = LAMP * dark;
            }
        }
    }
}
