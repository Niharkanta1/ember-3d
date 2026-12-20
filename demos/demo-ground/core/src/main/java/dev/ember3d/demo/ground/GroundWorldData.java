package dev.ember3d.demo.ground;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The demo's world from its data: the areas and hand-made places of {@code world/areas.json} (F3-090) and the sector
 * generator of {@code world/rules.json} over both. The scene and the tests read it the same way.
 */
final class GroundWorldData {

    static final String AREAS = "world.areas";
    static final String RULES = "world.rules";

    private GroundWorldData() {
    }

    /** The places the areas name; {@code json} gives a JSON asset by ID. */
    static Places places(Function<String, JsonValue> json) {
        return Places.read(json.apply(AREAS), "world/areas.json", json);
    }

    /** The generator over the areas and {@code places}. */
    static SectorGenerator generator(Function<String, JsonValue> json, Places places) {
        List<RoomModule> modules = new ArrayList<>(AreaModules.parse(json.apply(AREAS), "world/areas.json"));
        modules.addAll(places.modules());
        return new SectorGenerator(ProcgenRules.parse(json.apply(RULES), "world/rules.json"), modules);
    }
}
