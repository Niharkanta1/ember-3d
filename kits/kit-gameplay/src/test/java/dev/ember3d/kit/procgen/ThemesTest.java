package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Themes and area modules read from data (F3-078). */
class ThemesTest {

    final JsonReader reader = new JsonReader();

    @Test
    void aThemeIsReadWithItsColoursAndLists() {
        Theme t = Theme.parse("quarry", reader.parse(TestGround.QUARRY), "quarry.theme.json");

        assertThat(t.id()).isEqualTo("quarry");
        assertThat(t.roughness()).isEqualTo(0.8f);
        assertThat(t.terraceHeight()).isEqualTo(2.5f);
        assertThat(t.waterLevel()).isEqualTo(-1f);
        assertThat(t.colour(Theme.Part.LOW)).isEqualTo(0x9a8f78ff);
        assertThat(t.colour(Theme.Part.SHORE, new Color())).isEqualTo(new Color(0xa89d80ff));
        Color light = t.linearColour(Theme.Part.SHORE, new Color());
        assertThat((float) Math.pow(light.r, 1 / 2.2)).as("the shaders turn it back")
                .isCloseTo(0xa8 / 255f, org.assertj.core.data.Offset.offset(0.001f));
        assertThat(light.r).isLessThan(0.45f);
        assertThat(t.props()).isNull();
        Theme forest = Theme.parse("forest", reader.parse(TestGround.FOREST), "forest.theme.json");
        assertThat(forest.trees()).isEqualTo("cover.forest-trees");
    }

    @Test
    void aBrokenThemeReportsEveryProblemWithItsFileAndField() {
        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> Theme.parse("swamp", reader.parse("""
                { "roughness": 3, "waterLevel": "low", "fog": 1,
                  "colours": { "low": "#12345", "high": "#ffffff", "slope": "#000000", "cliff": "#000000",
                               "path": "#000000", "shore": "#000000", "sky": "#000000" },
                  "grass": 5 }"""), "themes/swamp.theme.json"));

        assertThat(e.getMessage()).startsWith("Theme 'swamp' is invalid");
        assertThat(e.problems()).containsExactly(
                "themes/swamp.theme.json: unknown key \"fog\"",
                "themes/swamp.theme.json: \"roughness\" must be 0.0 to 1.5 (was 3.0)",
                "themes/swamp.theme.json: \"terraceHeight\" must be a number from 0.5 to 10.0",
                "themes/swamp.theme.json: \"waterLevel\" must be a number from -20.0 to 20.0",
                "themes/swamp.theme.json: colours: unknown colour \"sky\" (known: low, high, slope, cliff, path, "
                        + "shore)",
                "themes/swamp.theme.json: colours.low must be \"#rrggbb\" (was \"#12345\")",
                "themes/swamp.theme.json: \"grass\" must be an asset ID");
    }

    @Test
    void themesLoadFromTheManifestInOrderOfId() {
        MeshAssets assets = new MeshAssets();
        assets.json.put("theme.ruins", reader.parse(TestGround.RUINS));
        assets.json.put("theme.forest", reader.parse(TestGround.FOREST));
        assets.json.put("prefab.tree", reader.parse("{}"));

        Themes themes = Themes.load(assets, "theme.");

        assertThat(themes.list()).extracting(Theme::id).containsExactly("forest", "ruins");
        assertThat(themes.get("ruins").terraceHeight()).isEqualTo(3f);
        assertThat(themes.get("quarry")).isNull();
    }

    @Test
    void aBrokenThemeFileOrNoneStopsTheLoad() {
        MeshAssets assets = new MeshAssets();
        ProcgenException none = catchThrowableOfType(ProcgenException.class, () -> Themes.load(assets, "theme."));
        assertThat(none.problems()).containsExactly("the manifest has no JSON asset \"theme.<id>\"");

        assets.json.put("theme.forest", reader.parse(TestGround.FOREST));
        assets.json.put("theme.swamp", reader.parse("{ \"roughness\": 1 }"));
        ProcgenException broken = catchThrowableOfType(ProcgenException.class, () -> Themes.load(assets, "theme."));
        assertThat(broken.getMessage()).startsWith("Themes are invalid");
        assertThat(broken.problems()).first().asString().startsWith("theme/swamp.json: ");
    }

    @Test
    void areaModulesBecomeRoomModulesWithGates() {
        List<RoomModule> modules = TestGround.modules();

        assertThat(modules).hasSize(7);
        RoomModule basin = modules.get(6);
        assertThat(basin.asset()).isEqualTo("area.basin");
        assertThat(basin.width()).isEqualTo(2);
        assertThat(basin.depth()).isEqualTo(2);
        assertThat(basin.hasTag("theme:quarry")).isTrue();
        assertThat(basin.socketCount()).isEqualTo(4);
        assertThat(basin.socket(1).side()).isEqualTo(RoomGrid.PLUS_Z);
        assertThat(basin.socket(1).cellX()).isEqualTo(1);
        assertThat(basin.socket(1).tag()).isEqualTo("door");
    }

    @Test
    void brokenAreaModulesReportEveryProblem() {
        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> AreaModules.parse(reader.parse("""
                { "version": 1, "areas": [
                  { "id": "area.huge", "size": [4, 1], "gates": [ { "cell": [0, 0], "side": "+Z" } ] },
                  { "id": "area.shut", "size": [1, 1], "gates": [] },
                  { "id": "area.odd", "size": [1, 1], "gates": [ { "cell": [0, 0], "side": "up" } ], "w": 1 },
                  { "id": "area.inner", "size": [2, 1], "gates": [ { "cell": [0, 0], "side": "+X" } ] }
                ] }"""), "areas.json"));

        assertThat(e.problems()).containsExactly(
                "areas.json, area 0: \"size\" must be 1 to 3 cells each way (was 4 x 1)",
                "areas.json, area 1: \"gates\" must list at least one gate",
                "areas.json, area 2: unknown key \"w\"",
                "areas.json, area 2, gate 0: needs \"cell\": [x, z] and \"side\": one of +Z, +X, -Z, -X",
                "areas.json, area 3: area.inner, socket 0: cell 0, 0, side +X is not an outer edge of the footprint");
    }
}
