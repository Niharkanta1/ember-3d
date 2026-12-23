package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Selectable;
import java.util.Random;

/** Two computer players on a map without a window (F3-150). The map is the same for both, turned round its middle. */
final class MatchWorld {

    static final int SIZE = 96;
    static final String BUILDINGS = """
            { "version": 1, "resources": ["wood", "gold"], "buildings": {
              "keep": { "prefab": "b.keep", "size": [4, 4], "price": { "wood": 400, "gold": 200 }, "seconds": 60,
                "makes": ["worker"], "stores": ["wood", "gold"], "room": 10 },
              "house": { "prefab": "b.house", "size": [2, 2], "price": { "wood": 40 }, "seconds": 12, "room": 8 },
              "barracks": { "prefab": "b.barracks", "size": [3, 3], "price": { "wood": 120 }, "seconds": 25,
                "makes": ["soldier", "archer", "ram"] },
              "store": { "prefab": "b.store", "size": [2, 2], "price": { "wood": 60 }, "seconds": 15,
                "stores": ["wood", "gold"] },
              "tower": { "prefab": "b.tower", "size": [2, 2], "price": { "wood": 60, "gold": 60 }, "seconds": 25,
                "needs": ["barracks"] } } }""";
    static final String UNITS = """
            { "version": 1, "units": {
              "worker": { "prefab": "u.worker", "price": { "wood": 30 }, "seconds": 9 },
              "soldier": { "prefab": "u.soldier", "price": { "wood": 20, "gold": 20 }, "seconds": 11 },
              "archer": { "prefab": "u.archer", "price": { "wood": 35, "gold": 10 }, "seconds": 11 },
              "ram": { "prefab": "u.ram", "price": { "wood": 80, "gold": 30 }, "seconds": 18, "room": 2 } } }""";
    static final String DAMAGE = """
            { "version": 1, "damage": {
              "sword": { "iron": 0.7, "stone": 0.35 }, "arrow": { "iron": 0.6, "stone": 0.1 },
              "ram": { "stone": 1.5, "iron": 0.3, "cloth": 0.3 } } }""";
    static final String PLAN = """
            { "version": 1, "main": "keep", "worker": "worker", "workers": 20, "house": "house",
              "gather": { "wood": 3, "gold": 2 },
              "build": ["house", "barracks", "store", "tower", "barracks", "store", "tower"],
              "army": { "soldier": 4, "archer": 3, "ram": 1 }, "attackWith": 8, "more": 4 }""";

    final EconomyWorld e = new EconomyWorld(BUILDINGS, UNITS, SIZE);
    final World world = e.w.world;
    final FogOfWar[] fogs = {null, new FogOfWar(world, 1, 0f, 0f, SIZE, SIZE),
            new FogOfWar(world, 2, 0f, 0f, SIZE, SIZE)};
    final Commander[] players = new Commander[3];
    final CommanderSystem thinking = new CommanderSystem(world);
    final UnitFightSystem fights;

    /** @param teams 1 for somebody alone, 2 for a match */
    MatchWorld(long seed, int teams, float skill1, float skill2) {
        FogSystem fog = new FogSystem(world);
        fights = new UnitFightSystem(world, e.w.events, e.w.orders, e.w.moving, e.health,
                DamageTable.parse(new JsonReader().parse(DAMAGE), "damage.json")).setFog(fog);
        world.addSystem(thinking);
        world.addSystem(fog.add(fogs[1]).add(fogs[2]));
        world.addSystem(fights);
        e.buildings.setFog(fog);
        e.gathering.setFog(fog);
        e.addSystems();
        Random random = new Random(seed);
        float[][] trees = new float[16][];
        for (int i = 0; i < trees.length; i++) {
            float angle = random.nextFloat() * 6.28f;
            float far = 9f + random.nextFloat() * (i < 10 ? 6f : 18f);
            trees[i] = new float[] {18f + far * (float) Math.cos(angle), 18f + far * (float) Math.sin(angle)};
        }
        CommanderPlan plan = CommanderPlan.parse(new JsonReader().parse(PLAN), "plan.json", e.types);
        for (int team = 1; team <= 2; team++) {
            for (float[] t : trees) {
                if (t[0] > 2f && t[1] > 2f) {
                    tree(team, "wood", 300, t[0], t[1]);
                }
            }
            tree(team, "gold", 900, 26f, 12f);
            tree(team, "gold", 900, 12f, 27f);
            tree(team, "gold", 1500, 44f, 30f);
            int start = world.create();
            world.add(start, new Transform()).teleport(at(team, 18f), 0f, at(team, 18f));
            world.add(start, new StartPlace()).team = team;
            if (team > teams) {
                continue;
            }
            int corner = team == 1 ? 16 : SIZE - 20;
            e.buildings.place(e.types.building("keep"), corner, corner, 0, team);
            e.stocks.of(team).add("wood", 150);
            e.stocks.of(team).add("gold", 80);
            for (int i = 0; i < 5; i++) {
                e.production.spawn(e.types.unit("worker"), team, at(team, 21.5f), 0f, at(team, 15f + i));
            }
            players[team] = new Commander(world, team, plan, e.w.orders, e.buildings, e.production, e.stocks,
                    fogs[team], e.w.events, seed);
            players[team].skill = team == 1 ? skill1 : skill2;
            thinking.add(players[team]);
        }
        e.w.steps(1);
        fogs[1].lookNow();
        fogs[2].lookNow();
    }

    static float at(int team, float v) {
        return team == 1 ? v : SIZE - v;
    }

    private void tree(int team, String kind, int left, float x, float z) {
        int n = e.node(kind, left, (float) Math.floor(at(team, x)) + 0.5f, (float) Math.floor(at(team, z)) + 0.5f);
        world.add(n, new Team()).id = -1;
        world.add(n, new Selectable()).kind = kind;
    }

    boolean out(int team) {
        IntArray own = new IntArray();
        e.buildings.of(team, own);
        return own.isEmpty() || players[team].gaveUp();
    }

    float minutes() {
        return e.w.time.fixedTick() / 3600f;
    }

    /** Plays until one is out; 0 for nobody within the minutes. */
    int play(float minutes) {
        while (minutes() < minutes) {
            e.w.steps(60);
            boolean first = out(1);
            boolean second = out(2);
            if (first || second) {
                return first ? 2 : 1;
            }
        }
        return 0;
    }

    int count(int team, Class<?> with) {
        IntArray all = world.family(with).entities();
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            Team t = world.get(all.get(i), Team.class);
            Health h = world.get(all.get(i), Health.class);
            n += t != null && t.id == team && (h == null || !h.dead) && world.has(all.get(i), Unit.class) ? 1 : 0;
        }
        return n;
    }
}
