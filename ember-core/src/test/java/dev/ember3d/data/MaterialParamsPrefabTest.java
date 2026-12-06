package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The {@code params} kind (F3-011, Q2): MaterialParams and Model.material in prefabs. */
class MaterialParamsPrefabTest {

    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibraryTest.FakeAssets assets = new PrefabLibraryTest.FakeAssets();
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
    final World world = new World(false);

    @Test
    void everyValueFormOfThePrefabFile() {
        assets.put("enemy", """
                { "version": 1, "components": {
                  "Model": { "asset": "model.pawn", "material": "material.enemy" },
                  "MaterialParams": { "flash": 0.5, "lit": true, "tint": "#ff000080", "offset": [1, 2],
                    "dir": [0, 1, 0], "weights": [1, 2, 3, 4], "mask": "tex.mask" } } }
                """);

        int e = prefabs.spawn(world, "enemy", 0f, 0f, 0f);

        assertThat(world.get(e, Model.class).material).isEqualTo("material.enemy");
        MaterialParams p = world.get(e, MaterialParams.class);
        assertThat(p.size()).isEqualTo(7);
        assertThat(p.getFloat("flash")).isEqualTo(0.5f);
        assertThat(p.getFloat("lit")).isEqualTo(1f);
        assertThat(p.getColor("tint", new Color())).isEqualTo(Color.valueOf("ff000080"));
        assertThat(p.getColor("offset", new Color())).isEqualTo(new Color(1f, 2f, 0f, 0f));
        assertThat(p.getColor("weights", new Color())).isEqualTo(new Color(1f, 2f, 3f, 4f));
        assertThat(p.getTexture("mask")).isEqualTo("tex.mask");
    }

    @Test
    void badValuesAreListedWithTheirKeys() {
        assets.put("bad", """
                { "version": 1, "components": { "MaterialParams": { "a": "#12", "b": [1], "c": { "x": 1 },
                  "d": [1, "two"] } } }
                """);

        PrefabException e = catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "bad", 0f, 0f, 0f));

        assertThat(e.problems()).containsExactly(
                "prefabs/bad.json: MaterialParams.a: \"#12\" is not a colour (expected \"#RRGGBB\" or \"#RRGGBBAA\")",
                "prefabs/bad.json: MaterialParams.b: expected a number, true/false, a colour \"#RRGGBB\", a list of "
                        + "2-4 numbers or a texture ID, got a list of 1",
                "prefabs/bad.json: MaterialParams.c: expected a number, true/false, a colour \"#RRGGBB\", a list of "
                        + "2-4 numbers or a texture ID, got an object",
                "prefabs/bad.json: MaterialParams.d: [1] must be a number");
    }

    @Test
    void spawnOverridesAndResetSetParameters() {
        assets.put("enemy", """
                { "version": 1, "components": { "MaterialParams": { "flash": 0 } } }
                """);

        int e = prefabs.spawn(world, "enemy", 0f, 0f, 0f, Map.of("MaterialParams.flash", 1f,
                "MaterialParams.tint", Color.RED));
        MaterialParams p = world.get(e, MaterialParams.class);
        assertThat(p.getFloat("flash")).isEqualTo(1f);
        assertThat(p.getColor("tint", new Color())).isEqualTo(Color.RED);

        p.set("flash", 0.3f).set("extra", 2f);
        prefabs.reset("enemy", List.of(p));

        assertThat(p.getFloat("flash")).as("back to the prefab's value").isZero();
        assertThat(p.has("extra")).as("values the prefab does not set are removed").isFalse();
        assertThat(p.has("tint")).isFalse();
    }
}
