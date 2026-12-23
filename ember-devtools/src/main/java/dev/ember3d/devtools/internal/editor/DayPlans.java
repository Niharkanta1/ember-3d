package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.DayPlan;
import dev.ember3d.kit.ai.Schedule;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** The schedules of people (F3-136): which there are, and what is wrong in their files and with those who have one. */
final class DayPlans {

    /** The component's name in data. */
    static final String COMPONENT = "Schedule";

    private final Assets assets;
    private final Quests quests;
    /** The open map while it is checked, else null. */
    private World world;
    private String map;

    /** @param quests knows the places of all maps; may be null for {@link #ids} only */
    DayPlans(Assets assets, Quests quests) {
        this.assets = assets;
        this.quests = quests;
    }

    /** The schedules that are loaded and have no mistake. */
    List<String> ids() {
        return new ArrayList<>(read(new ArrayList<>()).keySet());
    }

    private Map<String, DayPlan> read(List<String> wrong) {
        Map<String, DayPlan> out = new TreeMap<>();
        for (String id : assets.ids()) {
            if (!"json".equals(assets.type(id)) || !assets.isLoaded(id)
                    || !DayPlan.isDayPlan(assets.get(id, JsonValue.class))) {
                continue;
            }
            try {
                DayPlan plan = DayPlan.parse(assets.get(id, JsonValue.class), id);
                if (out.putIfAbsent(plan.id(), plan) != null) {
                    wrong.add(id + ": the schedule \"" + plan.id() + "\" is in another file too");
                    continue;
                }
                if (world != null) {
                    places(plan, id, wrong);
                }
            } catch (IllegalArgumentException e) {
                wrong.addAll(List.of(e.getMessage().split("\n")));
            }
        }
        return out;
    }

    private void places(DayPlan plan, String id, List<String> wrong) {
        List<String> all = new ArrayList<>(plan.places());
        all.addAll(plan.ways());
        all.stream().distinct().filter(tag -> !quests.place(tag, world, map))
                .forEach(tag -> wrong.add(id + ": no map has a spawn point \"" + tag + "\""));
    }

    /**
     * What may be wrong in all schedule files that are loaded, and with whoever has a schedule in the open map.
     *
     * @param world the open map, which may have places that are not saved yet
     */
    List<String> check(World world, String map) {
        this.world = world;
        this.map = map;
        List<String> out = new ArrayList<>();
        Map<String, DayPlan> plans = read(out);
        IntArray entities = new IntArray();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Schedule schedule = world.get(entity, Schedule.class);
            if (schedule == null) {
                continue;
            }
            String who = map + ", object \"" + Exits.name(world, entity) + "\": ";
            DayPlan plan = plans.get(schedule.id == null ? "" : schedule.id);
            if (schedule.id == null || schedule.id.isEmpty()) {
                out.add(who + "the Schedule has no id");
            } else if (plan == null) {
                out.add(who + "there is no schedule \"" + schedule.id + "\" without mistakes");
            } else {
                clips(world, entity, plan, who, out);
            }
            for (Class<?> needed : List.of(Brain.class, Walker.class, Intent.class)) {
                if (!world.has(entity, needed)) {
                    out.add(who + "it has a Schedule, but no " + needed.getSimpleName() + " to go anywhere");
                }
            }
        }
        this.world = null;
        return out;
    }

    private void clips(World world, int entity, DayPlan plan, String who, List<String> out) {
        Model model = world.get(entity, Model.class);
        if (plan.clips().isEmpty() || model == null || model.asset == null || !assets.contains(model.asset)
                || !assets.isLoaded(model.asset) || !"model".equals(assets.type(model.asset))) {
            return;
        }
        if (!world.has(entity, Animator.class)) {
            out.add(who + "its schedule has clips, but it has no Animator to play them");
            return;
        }
        List<String> known = new ArrayList<>();
        assets.get(model.asset, SceneAsset.class).animations.forEach(a -> known.add(a.id));
        plan.clips().stream().distinct().filter(clip -> !known.contains(clip)).forEach(clip -> out.add(who
                + "the model \"" + model.asset + "\" has no clip \"" + clip + "\", which its schedule plays"));
    }
}
