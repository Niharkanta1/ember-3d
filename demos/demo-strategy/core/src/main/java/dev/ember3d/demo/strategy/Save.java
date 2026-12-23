package dev.ember3d.demo.strategy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.Construction;
import dev.ember3d.kit.strategy.Gatherer;
import dev.ember3d.kit.strategy.Production;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A running match as data and back. Everything that can be an order's target has a number: its place in the lists of
 * nodes, buildings and units, in this order.
 */
final class Save {

    private Save() {
    }

    // ---- Writing -------------------------------------------------------------------------------------------------

    static SaveData save(Field f, Setup setup, float seconds) {
        World world = f.world;
        SaveData out = new SaveData().set("map", setup.map()).set("skill", setup.skill()).set("colour", setup.colour())
                .set("seconds", seconds);
        IntIntMap numbers = new IntIntMap();
        IntArray nodes = sorted(world.family(ResourceNode.class, Transform.class));
        IntArray buildings = new IntArray();
        for (int team = Field.ME; team <= Field.THEY; team++) {
            f.buildings.of(team, buildings);
        }
        IntArray units = sorted(world.family(Unit.class, Transform.class, Team.class));
        for (IntArray all : new IntArray[] {nodes, buildings, units}) {
            for (int i = 0; i < all.size; i++) {
                numbers.put(all.get(i), numbers.size);
            }
        }
        for (int i = 0; i < nodes.size; i++) {
            Transform t = world.get(nodes.get(i), Transform.class);
            out.list("nodes").add(new SaveData().set("x", t.position.x).set("z", t.position.z)
                    .set("left", world.get(nodes.get(i), ResourceNode.class).left));
        }
        for (int i = 0; i < buildings.size; i++) {
            out.list("buildings").add(building(f, buildings.get(i)));
        }
        Map<Order, Integer> orders = new IdentityHashMap<>();   // those with the same one are a group
        for (int i = 0; i < units.size; i++) {
            SaveData u = unit(world, units.get(i));
            OrderQueue q = world.get(units.get(i), OrderQueue.class);
            StringBuilder mine = new StringBuilder();
            for (int k = -1; q != null && q.now() != null && k < q.waiting(); k++) {
                Order o = k < 0 ? q.now() : q.waiting(k);
                Integer number = orders.get(o);
                if (number == null) {
                    number = orders.size();
                    orders.put(o, number);
                    int target = o.target() == null ? World.NONE : o.target().entity(world);
                    out.list("orders").add(new SaveData().set("kind", o.kind()).set("x", o.x()).set("z", o.z())
                            .set("yaw", Float.isNaN(o.yaw()) ? "" : Float.toString(o.yaw())).set("detail", o.detail())
                            .set("target", target == World.NONE ? -1 : numbers.get(target, -1)));
                }
                mine.append(mine.length() == 0 ? "" : " ").append(number);
            }
            out.list("units").add(u.set("orders", mine.toString()));
        }
        for (int team = Field.ME; team <= Field.THEY; team++) {
            SaveData side = out.child("side" + team);
            for (String kind : f.types.resources()) {
                side.set(kind, f.stocks.of(team).get(kind));
            }
            Field.Count c = f.counts[team];
            side.set("made", c.made).set("lost", c.lost).set("built", c.built).set("gathered", c.gathered)
                    .set("fog", Base64.getEncoder().encodeToString(f.fog.of(team).save()));
        }
        return out;
    }

    private static IntArray sorted(Family family) {
        IntArray all = new IntArray(family.entities());
        all.sort();
        return all;
    }

    private static SaveData building(Field f, int e) {
        World world = f.world;
        Transform t = world.get(e, Transform.class);
        int turns = Math.round(t.rotation.getYaw() / 90f) & 3;
        BuildingType type = f.buildings.type(e);
        SaveData out = new SaveData().set("type", type.name()).set("team", world.get(e, Team.class).id)
                .set("cellX", Math.round(t.position.x - type.width(turns) / 2f + f.half))
                .set("cellZ", Math.round(t.position.z - type.depth(turns) / 2f + f.half)).set("turns", turns)
                .set("health", health(world, e));
        Construction site = world.get(e, Construction.class);
        if (!f.buildings.finished(e) && site != null) {
            out.set("progress", site.progress);
        }
        Production p = world.get(e, Production.class);
        StringBuilder queue = new StringBuilder();
        for (int i = 0; p != null && i < p.size(); i++) {
            queue.append(i == 0 ? "" : " ").append(p.get(i).name());
        }
        Vector2 place = new Vector2();
        if (p != null && p.place(place)) {
            out.set("placeX", place.x).set("placeZ", place.y);
        }
        return out.set("queue", queue.toString()).set("made", p == null ? 0f : p.progress());
    }

    private static SaveData unit(World world, int e) {
        Transform t = world.get(e, Transform.class);
        SaveData out = new SaveData().set("type", world.get(e, Unit.class).type)
                .set("team", world.get(e, Team.class).id)
                .set("x", t.position.x).set("z", t.position.z).set("yaw", t.rotation.getYaw())
                .set("health", health(world, e));
        Gatherer g = world.get(e, Gatherer.class);
        return g == null ? out : out.set("kind", g.kind).set("carried", g.carried);
    }

    private static int health(World world, int e) {
        Health h = world.get(e, Health.class);
        return h.current < 0 ? h.max : h.current;
    }

    static Setup setup(SaveData from) {
        return new Setup(from.getString("map", Setup.FORDS), MathUtils.clamp(from.getInt("skill", 1), 0, 2),
                MathUtils.clamp(from.getInt("colour", 0), 0, Show.COLOURS.length - 1));
    }

    // ---- Reading -------------------------------------------------------------------------------------------------

    /** Into a field that was just made from the same map; between steps. */
    static void load(Field f, SaveData from) {
        f.restored();
        World world = f.world;
        IntArray numbers = new IntArray();
        nodes(f, from.list("nodes"), numbers);
        f.buildings.clear();   // the map's own; the save has those that still stand
        for (SaveData each : from.list("buildings")) {
            BuildingType type = f.types.building(each.getString("type", ""));
            int team = each.getInt("team", 1);
            int x = each.getInt("cellX", 0);
            int z = each.getInt("cellZ", 0);
            int turns = each.getInt("turns", 0);
            float progress = each.getFloat("progress", -1f);
            int e = progress < 0f ? f.buildings.place(type, x, z, turns, team)
                    : f.buildings.placeSite(type, x, z, turns, team, progress);
            world.get(e, Health.class).current = each.getInt("health", 1);
            String queue = each.getString("queue", "");
            if (!queue.isEmpty()) {
                f.production.restore(e, List.of(queue.split(" ")), each.getFloat("made", 0f));
            }
            if (each.has("placeX")) {
                f.production.setPlace(e, each.getFloat("placeX", 0f), each.getFloat("placeZ", 0f), null);
            }
            numbers.add(e);
        }
        for (SaveData each : from.list("units")) {
            int e = f.spawn(each.getString("type", "worker"), each.getInt("team", 1), each.getFloat("x", 0f),
                    each.getFloat("z", 0f));
            world.get(e, Transform.class).setRotation(each.getFloat("yaw", 0f), 0f, 0f);
            world.get(e, Health.class).current = each.getInt("health", 1);
            Gatherer g = world.get(e, Gatherer.class);
            if (g != null) {
                g.kind = each.getString("kind", "");
                g.carried = each.getInt("carried", 0);
            }
            numbers.add(e);
        }
        orders(f, from, numbers);
        stocks(f, from);
    }

    private static void nodes(Field f, List<SaveData> saved, IntArray numbers) {
        IntArray all = sorted(f.world.family(ResourceNode.class, Transform.class));
        for (SaveData each : saved) {
            int found = World.NONE;
            for (int i = 0; i < all.size && found == World.NONE; i++) {
                Transform t = f.world.get(all.get(i), Transform.class);
                if (t.position.dst2(each.getFloat("x", 0f), t.position.y, each.getFloat("z", 0f)) < 0.01f) {
                    found = all.removeIndex(i);
                }
            }
            if (found != World.NONE) {
                f.world.get(found, ResourceNode.class).left = each.getInt("left", 1);
            }
            numbers.add(found);
        }
        for (int i = 0; i < all.size; i++) {
            f.world.destroy(all.get(i));   // felled since
        }
    }

    private static void orders(Field f, SaveData from, IntArray numbers) {
        List<Order> orders = new ArrayList<>();
        for (SaveData each : from.list("orders")) {
            int target = each.getInt("target", -1);
            EntityRef ref = target < 0 || target >= numbers.size || numbers.get(target) == World.NONE ? null
                    : f.world.ref(numbers.get(target));
            String yaw = each.getString("yaw", "");
            orders.add(new Order(each.getString("kind", Order.STOP), each.getFloat("x", 0f), each.getFloat("z", 0f),
                    ref, yaw.isEmpty() ? Float.NaN : Float.parseFloat(yaw), each.getString("detail", "")));
        }
        List<SaveData> units = from.list("units");
        for (int i = 0; i < units.size(); i++) {
            String mine = units.get(i).getString("orders", "");
            List<Order> queue = new ArrayList<>();
            for (String number : mine.isEmpty() ? new String[0] : mine.split(" ")) {
                queue.add(orders.get(Integer.parseInt(number)));
            }
            f.world.get(numbers.get(numbers.size - units.size() + i), OrderQueue.class).restore(queue);
        }
    }

    private static void stocks(Field f, SaveData from) {
        for (int team = Field.ME; team <= Field.THEY; team++) {
            SaveData side = from.child("side" + team);
            for (String kind : f.types.resources()) {
                f.stocks.of(team).set(kind, side.getInt(kind, 0));
            }
            Field.Count c = f.counts[team];
            c.made = side.getInt("made", 0);
            c.lost = side.getInt("lost", 0);
            c.built = side.getInt("built", 0);
            c.gathered = side.getInt("gathered", 0);
            f.fog.of(team).load(Base64.getDecoder().decode(side.getString("fog", "")));
        }
    }
}
