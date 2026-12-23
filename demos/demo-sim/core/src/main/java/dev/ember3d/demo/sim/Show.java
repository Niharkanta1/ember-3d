package dev.ember3d.demo.sim;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.BakedAnimator;
import dev.ember3d.app.EngineContext;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.Colonist;
import dev.ember3d.kit.strategy.Heap;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.render.Model;
import java.util.ArrayList;

/** What one sees and hears of the valley: what people do, trees and fields in their season, snow, lamps at night. */
final class Show extends EntitySystem {

    private static final Color[] CLOTHES = {new Color(0.36f, 0.52f, 0.72f, 1f), new Color(0.72f, 0.36f, 0.28f, 1f),
        new Color(0.46f, 0.60f, 0.32f, 1f), new Color(0.80f, 0.62f, 0.28f, 1f), new Color(0.56f, 0.42f, 0.62f, 1f),
        new Color(0.82f, 0.78f, 0.68f, 1f), new Color(0.34f, 0.56f, 0.54f, 1f)};
    private static final Color[] BIRCH = {new Color(0.52f, 0.74f, 0.34f, 1f), new Color(0.38f, 0.60f, 0.28f, 1f),
        new Color(0.90f, 0.60f, 0.20f, 1f), new Color(0.92f, 0.95f, 1f, 1f)};
    private static final Color[] PINE = {new Color(0.24f, 0.46f, 0.28f, 1f), new Color(0.22f, 0.42f, 0.27f, 1f),
        new Color(0.26f, 0.42f, 0.26f, 1f), new Color(0.72f, 0.82f, 0.86f, 1f)};
    private static final Color[] CROP = {new Color(0.44f, 0.64f, 0.28f, 1f), new Color(0.66f, 0.70f, 0.30f, 1f),
        new Color(0.90f, 0.74f, 0.32f, 1f), new Color(0.90f, 0.93f, 0.98f, 1f)};
    private static final Color GLASS = new Color(0.22f, 0.26f, 0.30f, 1f);
    private static final Color LAMP = new Color(1f, 0.82f, 0.46f, 1f);
    private static final String IDLE = "Idle";
    private static final String RUN = "Running_A";
    private static final String CHOP = "1H_Melee_Attack_Chop";
    private static final String LIE = "Death_A";
    private static final float RUNS = 3.6f;

    private final Valley valley;
    private final Audio audio;
    private final EngineContext context;
    private final Family buildings;
    private final Family heaps;
    private final IntArray children = new IntArray();
    private int frame;
    private float quiet;
    private Valley.Season snow;

    Show(Valley valley, EngineContext context) {
        super(Phase.UPDATE, valley.world.family(Colonist.class, Model.class, Transform.class));
        this.valley = valley;
        this.context = context;
        audio = context.audio();
        buildings = valley.world.family(Building.class, Model.class);
        heaps = valley.world.family(Heap.class, Transform.class);
    }

    /** The colours of summer, for the picture behind the first menu. */
    static void summer(World world) {
        IntArray all = world.family(Model.class).entities();
        for (int i = 0; i < all.size; i++) {
            Model m = world.get(all.get(i), Model.class);
            Color[] colours = switch (m.asset) {
                case "model.tree-birch" -> BIRCH;
                case "model.tree-pine" -> PINE;
                case "model.field" -> CROP;
                default -> null;
            };
            if (colours != null) {
                m.tint.set(colours[Valley.Season.SUMMER.ordinal()]);
            }
        }
    }

    @Override
    public boolean runsWhenPaused() {
        return true;
    }

    /** How far the leaves have changed from the season before, over its first day. */
    private float turned() {
        return valley.dayOfSeason() > 1 || valley.clock.day() == 1 ? 1f : Math.min(1f, valley.clock.hour() / 20f);
    }

    private void leaves(Color[] all, Color out) {
        int now = valley.season().ordinal();
        out.set(all[(now + 3) % 4]).lerp(all[now], turned());
    }

    @Override
    protected void begin() {
        quiet -= context.time().unscaledDelta();
        ground();
        if (frame++ % 20 == 0) {
            nodes();
            things();
        }
    }

    /** The meadows are white in winter. */
    private void ground() {
        boolean white = valley.season() == Valley.Season.WINTER;
        if (snow == null || white != (snow == Valley.Season.WINTER)) {
            if (snow != null || white) {
                valley.ground.settings(context.assets().get(white ? "terrain.winter" : "terrain.valley",
                        JsonValue.class), new ArrayList<>());
            }
            snow = valley.season();
        }
    }

    private void nodes() {
        IntArray all = valley.nodes();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Model m = world().get(e, Model.class);
            ResourceNode n = world().get(e, ResourceNode.class);
            if (m == null || !n.kind.equals("wood")) {
                continue;
            }
            leaves(m.asset.endsWith("pine") ? PINE : BIRCH, m.tint);
            if (valley.board.isMarked(e)) {
                m.tint.lerp(LAMP, 0.35f);
            }
            Transform t = world().get(e, Transform.class);
            float big = 0.25f + 0.75f * (n.left > 0 ? 1f : valley.grown(e));
            if (Math.abs(t.scale.x - big) > 0.004f) {
                t.scale.set(big, big, big);
                t.settle();
            }
        }
    }

    private void things() {
        float hour = valley.clock.hour();
        float night = hour > 18f ? Math.min(1f, (hour - 18f) / 2f) : hour < 7f ? Math.min(1f, (7f - hour) / 1.5f) : 0f;
        IntArray all = buildings.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (world().get(e, Building.class).type.equals("field")) {
                leaves(CROP, world().get(e, Model.class).tint);
            }
            children.clear();
            world().transforms().getChildren(e, children);
            boolean finished = valley.buildings.finished(e);
            for (int k = 0; k < children.size; k++) {
                Model lamp = world().get(children.get(k), Model.class);
                if (lamp != null) {
                    lamp.visible = finished;
                    lamp.tint.set(GLASS).lerp(LAMP, night);
                }
            }
        }
        all = heaps.entities();
        for (int i = 0; i < all.size; i++) {
            if (!world().has(all.get(i), Model.class)) {
                Model m = new Model("model.heap");
                m.material = "material.team";
                m.instanced = true;
                m.tint.set(good(world().get(all.get(i), Heap.class).kind));
                world().add(all.get(i), m);
            }
        }
    }

    static Color good(String kind) {
        return switch (kind) {
            case "wood" -> new Color(0.62f, 0.42f, 0.24f, 1f);
            case "stone" -> new Color(0.62f, 0.63f, 0.66f, 1f);
            case "grain" -> new Color(0.92f, 0.78f, 0.38f, 1f);
            case "meals" -> new Color(0.86f, 0.48f, 0.30f, 1f);
            default -> new Color(0.50f, 0.58f, 0.70f, 1f);
        };
    }

    @Override
    protected void process(int e, float delta) {
        Colonist c = world().get(e, Colonist.class);
        Model m = world().get(e, Model.class);
        BakedAnimator a = world().get(e, BakedAnimator.class);
        Unit u = world().get(e, Unit.class);
        String name = world().name(e);
        m.tint.set(CLOTHES[name == null ? 0 : Math.floorMod(name.hashCode(), CLOTHES.length)]);
        float speed = (float) Math.sqrt(u.velocityX * u.velocityX + u.velocityZ * u.velocityZ);
        boolean sleeps = c.state == Colonist.State.SLEEPING && speed < 0.3f;
        m.visible = !(sleeps && c.comfort() != World.NONE);   // it is in the house
        if (a == null) {
            return;
        }
        if (sleeps) {
            loop(a, LIE, 1f);
            a.time = 10f;   // as it lies at the end
            a.speed = 0f;
        } else if (speed > 0.4f) {
            loop(a, RUN, MathUtils.clamp(speed / RUNS, 0.5f, 1.6f));
        } else if (c.state == Colonist.State.WORKING) {
            if (loop(a, CHOP, 1.2f) || a.time > 0.45f && a.time - delta * a.speed <= 0.45f) {
                Transform t = world().get(e, Transform.class);
                sound("sound.chop", t.position.x, t.position.z);
            }
        } else {
            loop(a, IDLE, 1f);
        }
    }

    private static boolean loop(BakedAnimator a, String clip, float speed) {
        boolean loops = !clip.equals(LIE);
        boolean other = !clip.equals(a.clip) || a.loop != loops;
        if (other) {
            a.play(clip, loops);
            a.time = clip.equals(IDLE) ? MathUtils.random(1f) : 0f;
        }
        a.speed = speed;
        return other;
    }

    /** Not more than some at a time. */
    private void sound(String id, float x, float z) {
        if (quiet <= 0.1f) {
            quiet = Math.max(0f, quiet) + 0.05f;
            audio.playAt(id, x, 1f, z, 0.3f, MathUtils.random(0.88f, 1.12f));
        }
    }
}
