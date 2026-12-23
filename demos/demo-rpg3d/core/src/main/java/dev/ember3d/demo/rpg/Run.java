package dev.ember3d.demo.rpg;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.quests.QuestState;

/** One of the measured runs, on the map that is loaded: {@code --run walk|talk|fight|day|quest} (F3-137). */
final class Run {

    static final String QUEST = "quest";
    private static final int MUCH = 500;
    /** A day in half a minute. */
    private static final float DAY_IN_HALF_A_MINUTE = 48f;      // minutes in a second
    /** Long enough to see each line and its shot. */
    private static final float LINE = 1.5f;
    private static final String[] ROUND = {"mill-near", "crypt", "forge-near", "field-near", "square"};

    private final World world;
    private final Place place;
    private final String name;
    private final Pilot pilot;
    private String told = "";
    private final IntArray near = new IntArray();

    Run(World world, Place place, String name) {
        this.world = world;
        this.place = place;
        this.name = name;
        pilot = new Pilot(world, place);
        switch (name) {
            case "walk", "talk" -> {
                pilot.lineSeconds = LINE;
                place.clock.set(1, 12f);
                place.schedules.settle();
            }
            case "day" -> place.clock.minutesPerSecond = DAY_IN_HALF_A_MINUTE;
            case "fight" -> boss();
            case QUEST -> quest();
            default -> throw new IllegalArgumentException("--run walk, talk, fight, day or quest (was " + name + ")");
        }
    }

    /** The map a run plays on. */
    static String map(String name) {
        return "fight".equals(name) ? "map.crypt" : RpgDemo.VILLAGE;
    }

    /** Each frame. */
    void update(float delta) {
        if (pilot.done()) {
            switch (name) {
                case "walk" -> {
                    for (String each : ROUND) {
                        pilot.walk(each);
                    }
                }
                case "talk" -> RunScripts.talks(pilot);
                case "day" -> pilot.walk("well").walk("stall-front").walk("square");
                default -> { }
            }
        }
        if ("fight".equals(name)) {       // it goes on as long as it is measured
            for (int i = 0; i < near.size; i++) {
                heal(near.get(i));
            }
            heal(place.player);
        }
        pilot.update(delta);
        if (QUEST.equals(name) && !pilot.doing.equals(told)) {
            told = pilot.doing;
            RpgDemo.out.accept("at " + told);
        }
    }

    /** Whether all is played that a run plays once. */
    boolean played() {
        return !QUEST.equals(name) || place.story.quests.state("lantern") == QuestState.DONE;
    }

    private void heal(int entity) {
        Health h = world.get(entity, Health.class);
        h.max = MUCH;
        h.current = MUCH;
    }

    /** Among the Warden and its bones, who all know it. */
    private void boss() {
        int warden = place.level.find("warden");
        world.get(place.player, Transform.class).teleport(place.at(warden).x, 0.05f,
                place.at(warden).z + 2.5f);
        for (int i = 0; i < place.foes.alive.size; i++) {
            int each = place.foes.alive.get(i);
            if (place.at(each).dst(place.at(warden)) < 8f) {
                near.add(each);
                Senses s = world.get(each, Senses.class);
                s.fieldOfView = 360f;
                s.memorySeconds = MUCH;
            }
        }
    }

    private void quest() {
        if (!RpgDemo.VILLAGE.equals(place.map)) {
            RunScripts.crypt(pilot);
            pilot.walk("the way up", 0.1f, () -> place.at(place.level.find("to-village")));
        } else if (place.story.count("lantern") > 0) {
            pilot.talk("miller", 0);
        } else {
            RunScripts.village(pilot);
            pilot.walk("the way down", 0.1f, () -> place.at(place.level.find("to-crypt")));
        }
    }
}
