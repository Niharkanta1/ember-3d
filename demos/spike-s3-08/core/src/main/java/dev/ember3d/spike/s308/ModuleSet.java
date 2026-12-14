package dev.ember3d.spike.s308;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/** Spike S3-08 (throwaway): the room modules from {@code rooms/modules.json}, in file order. */
final class ModuleSet {

    final float cell;
    private final List<RoomModule> modules = new ArrayList<>();

    ModuleSet(JsonValue root) {
        cell = root.getFloat("cell");
        for (JsonValue m = root.get("modules").child; m != null; m = m.next) {
            JsonValue s = m.get("sockets");
            int[][] sockets = new int[s.size][];
            int k = 0;
            for (JsonValue v = s.child; v != null; v = v.next) {
                sockets[k++] = v.asIntArray();
            }
            String id = m.getString("id");
            modules.add(new RoomModule(id, m.getInt("width"), m.getInt("depth"), m.get("tags").child.asString(),
                    m.getInt("props"), sockets));
        }
    }

    int size() {
        return modules.size();
    }

    RoomModule get(int index) {
        return modules.get(index);
    }

    int indexOf(String id) {
        for (int i = 0; i < modules.size(); i++) {
            if (modules.get(i).id.equals(id)) {
                return i;
            }
        }
        throw new IllegalArgumentException("No room module " + id);
    }
}
