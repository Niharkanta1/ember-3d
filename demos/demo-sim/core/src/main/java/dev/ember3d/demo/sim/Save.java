package dev.ember3d.demo.sim;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.Construction;
import dev.ember3d.kit.strategy.Heap;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.Workplace;
import dev.ember3d.save.SaveData;
import java.util.List;

/** A running valley as data and back. Who does what is not in it: they find their work again within a second. */
final class Save {

    private Save() {
    }

    static SaveData save(Valley v) {
        World world = v.world;
        SaveData out = new SaveData().set("came", v.came).set("sharp", v.sharp).set("judged", v.judged);
        v.clock.save(out.child("clock"));
        for (String good : v.types.resources()) {
            out.child("stock").set(good, v.stock.get(good));
        }
        for (String kind : Hud.WORK) {
            out.child("work").set(kind, v.board.priority(kind));
        }
        IntArray all = sorted(v.nodes());
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            ResourceNode n = world.get(e, ResourceNode.class);
            Vector3 p = world.get(e, Transform.class).position;
            SaveData each = new SaveData().set("x", p.x).set("z", p.z).set("left", n.left);
            if (v.board.isMarked(e)) {
                each.set("marked", true);
            }
            if (n.vanishes) {
                each.set("vanishes", true);
            } else if (n.left <= 0) {
                each.set("grown", v.grown(e));
            }
            out.list("nodes").add(each);
        }
        all.clear();
        v.buildings.of(Valley.ME, all);
        for (int i = 0; i < all.size; i++) {
            out.list("buildings").add(building(v, all.get(i)));
        }
        Family heaps = world.family(Heap.class, Transform.class);
        for (int i = 0; i < heaps.size(); i++) {
            Heap h = world.get(heaps.entities().get(i), Heap.class);
            Vector3 p = world.get(heaps.entities().get(i), Transform.class).position;
            out.list("heaps").add(new SaveData().set("kind", h.kind).set("amount", h.amount).set("x", p.x)
                    .set("z", p.z));
        }
        all = sorted(v.everybody());
        for (int i = 0; i < all.size; i++) {
            Transform t = world.get(all.get(i), Transform.class);
            SaveData each = new SaveData().set("name", world.name(all.get(i))).set("x", t.position.x)
                    .set("z", t.position.z).set("yaw", t.rotation.getYaw());
            v.people.save(all.get(i), each);
            out.list("people").add(each);
        }
        return out;
    }

    private static IntArray sorted(IntArray of) {
        IntArray all = new IntArray(of);
        all.sort();
        return all;
    }

    private static SaveData building(Valley v, int e) {
        Transform t = v.world.get(e, Transform.class);
        int turns = Math.round(t.rotation.getYaw() / 90f) & 3;
        BuildingType type = v.types.building(v.world.get(e, Building.class).type);
        SaveData out = new SaveData().set("type", type.name()).set("turns", turns)
                .set("cellX", Math.round(t.position.x - type.width(turns) / 2f + v.half))
                .set("cellZ", Math.round(t.position.z - type.depth(turns) / 2f + v.half));
        Construction site = v.world.get(e, Construction.class);
        if (!v.buildings.finished(e) && site != null) {
            out.set("progress", site.progress);
        } else if (v.world.has(e, Workplace.class)) {
            v.board.save(e, out);
        }
        return out;
    }

    /** Into a valley that was just made; between steps. */
    static void load(Valley v, SaveData from) {
        World world = v.world;
        v.buildings.clear();   // the map's own; the save has those that stand
        for (SaveData each : from.list("buildings")) {
            BuildingType type = v.types.building(each.getString("type", ""));
            int x = each.getInt("cellX", 0);
            int z = each.getInt("cellZ", 0);
            int turns = each.getInt("turns", 0);
            if (each.has("progress")) {
                v.buildings.placeSite(type, x, z, turns, Valley.ME, each.getFloat("progress", 0f));
            } else {
                int e = v.buildings.place(type, x, z, turns, Valley.ME);
                if (world.has(e, Workplace.class)) {
                    v.board.load(e, each);
                }
            }
        }
        nodes(v, from.list("nodes"));
        for (SaveData each : from.list("heaps")) {
            float x = each.getFloat("x", 0f);
            float z = each.getFloat("z", 0f);
            v.board.drop(each.getString("kind", "wood"), each.getInt("amount", 1), x, v.ground.heightAt(x, z), z);
        }
        for (String good : v.types.resources()) {
            v.stock.set(good, from.child("stock").getInt(good, 0));
        }
        for (String kind : Hud.WORK) {
            v.board.setPriority(kind, Math.max(0, Math.min(5, from.child("work").getInt(kind, 3))));
        }
        for (SaveData each : from.list("people")) {
            int e = v.put(each.getString("name", "Ada"), each.getFloat("x", 0f), each.getFloat("z", 0f));
            world.get(e, Transform.class).setRotation(each.getFloat("yaw", 0f), 0f, 0f);
            v.people.load(e, each);
        }
        v.clock.load(from.child("clock"));
        v.came = from.getInt("came", v.everybody().size);
        v.sharp = from.getBool("sharp", false);
        v.people.hands = v.sharp ? Valley.WITH_TOOLS : 1f;
        v.judged = from.getBool("judged", false);
    }

    private static void nodes(Valley v, List<SaveData> saved) {
        IntArray all = sorted(v.nodes());
        for (SaveData each : saved) {
            for (int i = 0; i < all.size; i++) {
                Vector3 p = v.world.get(all.get(i), Transform.class).position;
                if (Math.abs(p.x - each.getFloat("x", 0f)) < 0.1f && Math.abs(p.z - each.getFloat("z", 0f)) < 0.1f) {
                    int e = all.removeIndex(i);
                    ResourceNode n = v.world.get(e, ResourceNode.class);
                    n.left = each.getInt("left", 1);
                    n.vanishes = n.vanishes || each.getBool("vanishes", false);
                    v.setGrown(e, each.getFloat("grown", 1f));
                    if (each.getBool("marked", false)) {
                        v.board.mark(e);
                    }
                    break;
                }
            }
        }
        for (int i = 0; i < all.size; i++) {
            v.world.destroy(all.get(i));   // gone since
        }
    }
}
