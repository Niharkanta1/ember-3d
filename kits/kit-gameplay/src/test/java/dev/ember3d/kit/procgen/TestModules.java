package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;

/** Room modules made in code for the generator tests (F3-038), like a small KayKit room set. */
final class TestModules {

    static final String RULES = """
            { "version": 1, "grid": 8, "rooms": [16, 22],
              "modules": ["room.safe", "room.cross", "room.corridor", "room.corner", "room.tee", "room.hall",
                          "room.boss", "room.treasure"],
              "specials": [
                { "role": "boss", "place": "deepest", "lock": "key.boss" },
                { "role": "treasure", "place": "leaf" } ] }
            """;

    private TestModules() {
    }

    static ProcgenRules rules() {
        return rules(RULES);
    }

    static ProcgenRules rules(String json) {
        return ProcgenRules.parse(new JsonReader().parse(json), "test rules");
    }

    /** Sockets as {cellX, cellZ, side}, all tagged "door". */
    static RoomModule module(String asset, String role, int width, int depth, float weight, int[]... sockets) {
        List<RoomSocket> list = new ArrayList<>();
        for (int i = 0; i < sockets.length; i++) {
            list.add(new RoomSocket(i, sockets[i][0], sockets[i][1], sockets[i][2], "door", 0f, "socket-" + i));
        }
        return RoomModule.of(asset, role, width, depth, weight, List.of(), list);
    }

    static List<RoomModule> all() {
        return List.of(
                module("room.safe", "safe", 1, 1, 1f, s(0, 0, 0), s(0, 0, 1), s(0, 0, 2), s(0, 0, 3)),
                module("room.cross", "normal", 1, 1, 1f, s(0, 0, 0), s(0, 0, 1), s(0, 0, 2), s(0, 0, 3)),
                module("room.corridor", "normal", 1, 1, 2f, s(0, 0, 0), s(0, 0, 2)),
                module("room.corner", "normal", 1, 1, 1f, s(0, 0, 0), s(0, 0, 1)),
                module("room.tee", "normal", 1, 1, 1f, s(0, 0, 0), s(0, 0, 1), s(0, 0, 3)),
                module("room.hall", "normal", 2, 1, 1.5f, s(0, 0, 3), s(1, 0, 1), s(0, 0, 0), s(1, 0, 2)),
                module("room.boss", "boss", 2, 2, 1f, s(0, 0, 2)),
                module("room.treasure", "treasure", 1, 1, 1f, s(0, 0, 2)));
    }

    static SectorGenerator generator() {
        return new SectorGenerator(rules(), all());
    }

    static int[] s(int x, int z, int side) {
        return new int[] {x, z, side};
    }
}
