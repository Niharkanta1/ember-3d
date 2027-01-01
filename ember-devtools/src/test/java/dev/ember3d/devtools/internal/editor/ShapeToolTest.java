package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.shapes.LevelShape;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Drawing greybox shapes, changing their sides, and corners that stay together (F3-170), without a window. */
class ShapeToolTest {

    private final GreyboxSettings settings = new GreyboxSettings();

    /** From above onto a point of the ground. */
    private static Ray over(float x, float z) {
        return new Ray(new Vector3(x, 20f, z), new Vector3(0f, -1f, 0f));
    }

    /** From the front onto a point above x, z 0 of the line that is pulled along. */
    private static Ray at(float x, float y, float z) {
        return new Ray(new Vector3(x, y, z + 20f), new Vector3(0f, 0f, -1f));
    }

    private static BoundingBox box(ShapeTool.Part part) {
        LevelShape shape = LevelShape.read(part.shape(), "test", new ArrayList<>());
        assertThat(shape).isNotNull();
        return shape.bounds(new BoundingBox()).mul(new Matrix4(part.at(), part.turn(), new Vector3(1f, 1f, 1f)));
    }

    private static void spans(BoundingBox box, float x0, float y0, float z0, float x1, float y1, float z1) {
        assertThat(new float[] {box.min.x, box.min.y, box.min.z, box.max.x, box.max.y, box.max.z})
                .containsExactly(new float[] {x0, y0, z0, x1, y1, z1}, within(2e-3f));
    }

    private ShapeTool drawn(ShapeTool.What what, float x0, float z0, float x1, float z1) {
        ShapeTool tool = new ShapeTool(what, settings);
        assertThat(tool.press(new Vector3(x0, 0f, z0), Vector3.Y, false, 0.25f)).isFalse();
        tool.move(over(x1, z1), 0.25f);
        return tool;
    }

    @Test
    void aBoxIsItsBaseAndItsHeight() {
        ShapeTool tool = drawn(ShapeTool.What.BOX, 1.1f, 2f, -2.9f, 4.05f);
        assertThat(tool.release()).isFalse();
        assertThat(tool.stage()).isEqualTo(ShapeTool.Stage.HEIGHT);
        tool.move(at(-3f, 1.6f, 4f), 0.25f);
        spans(box(tool.parts().get(0)), -3f, 0f, 2f, 1f, 1.5f, 4f);
        assertThat(tool.press(null, null, false, 0.25f)).isTrue();
    }

    @Test
    void numbersAreTyped() {
        ShapeTool tool = drawn(ShapeTool.What.BOX, 0f, 0f, -1f, 1f);
        for (char c : "4\t6\t2.5".toCharArray()) {
            if (c == '\t') {
                tool.next();
            } else {
                tool.type(c);
            }
        }
        assertThat(tool.measures()).isEqualTo("4 m x 6 m x [2.5] m");
        assertThat(tool.enter()).isTrue();
        spans(box(tool.parts().get(0)), -4f, 0f, 0f, 0f, 2.5f, 6f);
    }

    @Test
    void aShapeOnAWallComesOutOfIt() {
        ShapeTool tool = new ShapeTool(ShapeTool.What.BOX, settings);
        tool.press(new Vector3(1f, 1f, 5f), new Vector3(0f, 0f, 1f), true, 0.25f);
        tool.move(new Ray(new Vector3(2f, 2f, 9f), new Vector3(0f, 0f, -1f)), 0.25f);
        tool.release();
        tool.move(new Ray(new Vector3(2f, 20f, 5.5f), new Vector3(0f, -1f, 0f)), 0.25f);
        spans(box(tool.parts().get(0)), 1f, 1f, 5f, 2f, 2f, 5.5f);
    }

    @Test
    void stairsRiseTheWayTheyAreDrawn() {
        for (float[] to : new float[][] {{1f, -4f}, {1f, 4f}, {4f, 1f}, {-4f, 1f}}) {
            ShapeTool tool = drawn(ShapeTool.What.RAMP, 0f, 0f, to[0], to[1]);
            tool.release();
            tool.type('2');
            ShapeTool.Part part = tool.parts().get(0);
            Vector3 high = new Vector3(0f, 0f, -1f);
            part.turn().transform(high);
            Vector3 along = Math.abs(to[0]) > 1f ? new Vector3(Math.signum(to[0]), 0f, 0f)
                    : new Vector3(0f, 0f, Math.signum(to[1]));
            assertThat(high.dst(along)).isLessThan(1e-3f);
            spans(box(part), Math.min(0f, to[0]), 0f, Math.min(0f, to[1]), Math.max(0f, to[0]), 2f,
                    Math.max(0f, to[1]));
        }
        ShapeTool stairs = drawn(ShapeTool.What.STAIRS, 0f, 0f, 1f, 4f);
        stairs.release();
        stairs.type('2');
        assertThat(stairs.parts().get(0).shape().getInt("steps")).isEqualTo(10);
    }

    @Test
    void aRoomIsAFloorAndFourWallsThatClose() {
        settings.ceiling = true;
        ShapeTool tool = drawn(ShapeTool.What.ROOM, -6f, -4f, 6f, 4f);
        assertThat(tool.release()).isTrue();
        List<ShapeTool.Part> parts = tool.parts();
        assertThat(parts.stream().map(ShapeTool.Part::name)).containsExactly("room", "floor", "wall-north",
                "wall-south", "wall-east", "wall-west", "ceiling");
        spans(box(parts.get(1)), -6.2f, -0.2f, -4.2f, 6.2f, 0f, 4.2f);
        spans(box(parts.get(2)), -6.2f, 0f, -4.2f, 6.2f, 3f, -4f);
        spans(box(parts.get(4)), 6f, 0f, -4f, 6.2f, 3f, 4f);
        spans(box(parts.get(6)), -6.2f, 3f, -4.2f, 6.2f, 3.2f, 4.2f);
    }

    @Test
    void wallsAlongAnOutlineLeaveNoGapAtItsCorners() {
        ShapeTool tool = new ShapeTool(ShapeTool.What.OUTLINE_ROOM, settings);
        float[][] corners = {{0f, 0f}, {6f, 0f}, {6f, 4f}, {3f, 4f}, {3f, 8f}, {0f, 8f}};
        for (float[] c : corners) {
            tool.move(over(c[0], c[1]), 0.25f);
            assertThat(tool.press(new Vector3(c[0], 0f, c[1]), Vector3.Y, false, 0.25f)).isFalse();
        }
        tool.move(over(0f, 0f), 0.25f);
        assertThat(tool.press(null, null, false, 0.25f)).isTrue();
        List<ShapeTool.Part> parts = tool.parts();
        assertThat(parts).hasSize(8);
        List<BoundingBox> walls = parts.subList(2, 8).stream().map(ShapeToolTest::box).toList();
        Vector3 from = parts.get(0).at();
        // the outer corner of each corner that points out is in one of the walls, and no wall is in the room
        for (float[] c : new float[][] {{-0.1f, -0.1f}, {6.1f, -0.1f}, {6.1f, 4.1f}, {3.1f, 8.1f}, {-0.1f, 8.1f}}) {
            Vector3 p = new Vector3(c[0], 1f, c[1]).sub(from);
            assertThat(walls.stream().filter(w -> w.contains(p)).count()).as("%s", p).isEqualTo(1);
        }
        for (float[] c : new float[][] {{0.1f, 0.1f}, {5.9f, 3.9f}, {2.9f, 7.9f}, {2.9f, 4.1f}}) {
            Vector3 p = new Vector3(c[0], 1f, c[1]).sub(from);
            assertThat(walls.stream().anyMatch(w -> w.contains(p))).isFalse();
        }
    }

    @Test
    void anOutlineThatCrossesItselfIsNotTaken() {
        ShapeTool tool = new ShapeTool(ShapeTool.What.OUTLINE, settings);
        for (float[] c : new float[][] {{0f, 0f}, {4f, 4f}, {4f, 0f}, {0f, 4f}}) {
            tool.move(over(c[0], c[1]), 0.25f);
            tool.press(new Vector3(c[0], 0f, c[1]), Vector3.Y, false, 0.25f);
        }
        assertThat(tool.enter()).isFalse();
        assertThat(tool.problem()).contains("crosses itself");
        assertThat(tool.back()).isTrue();
        assertThat(tool.enter()).isFalse();   // closed: on to the height
        assertThat(tool.stage()).isEqualTo(ShapeTool.Stage.HEIGHT);
    }

    // ---- Sides ----

    private static MapDocument.Item item(String json) {
        JsonValue map = new JsonReader().parse("{ \"version\": 6, \"objects\": [" + json + "] }");
        return new MapDocument("test", map).state().items().get(0);
    }

    private static Matrix4 place(MapDocument.Item item) {
        Transform t = item.pose(new Transform());
        return new Matrix4(t.position, t.rotation, t.scale);
    }

    @Test
    void theOppositeSideStaysWhereItIs() {
        for (String shape : new String[] {"\"kind\": \"box\", \"size\": [4, 3, 2]",
            "\"kind\": \"stairs\", \"size\": [4, 3, 2], \"steps\": 5", "\"kind\": \"cylinder\", \"radius\": 1, "
            + "\"height\": 3, \"sides\": 4", "\"kind\": \"wall\", \"size\": [4, 3, 0.2], \"openings\": ["
            + "{ \"at\": [1, 0.5], \"size\": [1, 1] } ]"}) {
            MapDocument.Item item = item("{ \"name\": \"a\", \"shape\": { " + shape + " }, \"position\": [3, 1, -2], "
                    + "\"rotation\": [30, 10, 5], \"scale\": [2, 1, 1.5] }");
            for (int i = 0; i < 6; i++) {
                ShapeHandles.Dot dot = ShapeSides.of(item, place(item), null).get(i);
                MapDocument.Item now = ShapeSides.apply(item, dot.value().of(dot.distance() + 0.7f));
                ShapeHandles.Dot moved = ShapeSides.of(now, place(now), null).get(i);
                // a cylinder's other two sides grow too, so only the way that is dragged counts
                assertThat(new Vector3(moved.from()).sub(dot.from()).dot(dot.along())).as(shape + i)
                        .isEqualTo(0f, within(2e-3f));
                assertThat(moved.distance()).as(shape + i).isEqualTo(dot.distance() + 0.7f, within(3e-3f));
            }
        }
    }

    @Test
    void openingsStayInPlaceAndMove() {
        MapDocument.Item wall = item("{ \"name\": \"w\", \"shape\": { \"kind\": \"wall\", \"size\": [6, 3, 0.2], "
                + "\"openings\": [ { \"at\": [1, 0], \"size\": [1, 2] } ] } }");
        List<ShapeHandles.Dot> dots = ShapeSides.of(wall, place(wall), null);
        assertThat(dots).hasSize(6 + 4);   // a door has no dot below
        MapDocument.Item longer = ShapeSides.apply(wall, dots.get(0).value().of(8f));
        assertThat(place(longer).getTranslation(new Vector3()).x + opening(longer, "at", 0)).isEqualTo(1f);
        MapDocument.Item slid = ShapeSides.apply(wall, dots.get(6).value().of(1f));
        assertThat(opening(slid, "at", 0)).isEqualTo(-2f);
        MapDocument.Item wider = ShapeSides.apply(wall, dots.get(8).value().of(1.6f));
        assertThat(opening(wider, "size", 0)).isEqualTo(1.6f);
        assertThat(opening(wider, "at", 0) - 0.8f).isEqualTo(0.5f, within(1e-3f));
    }

    private static float opening(MapDocument.Item wall, String key, int index) {
        return MapDocument.value(wall.json(), "shape").get("openings").get(0).get(key).getFloat(index);
    }

    @Test
    void aSideStopsAtWhatIsInTheWay() {
        MapDocument.Item box = item("{ \"name\": \"a\", \"shape\": { \"kind\": \"box\", \"size\": [2, 1, 2] } }");
        ShapeHandles.Dot dot = ShapeSides.of(box, place(box), (at, way) -> 0.6f).get(0);
        MapDocument.Item now = ShapeSides.apply(box, dot.value().of(9f));
        assertThat(ShapeSides.size(MapDocument.value(now.json(), "shape"))[0]).isEqualTo(2.6f);
    }

    // ---- Corners ----

    @Test
    void aMovedWallTakesItsRoomAlong() {
        ShapeTool tool = drawn(ShapeTool.What.ROOM, -6f, -4f, 6f, 4f);
        tool.release();
        StringBuilder json = new StringBuilder("{ \"name\": \"room\" }");
        for (ShapeTool.Part part : tool.parts().subList(1, 6)) {
            Quaternion q = part.turn();
            json.append(", { \"name\": \"").append(part.name()).append("\", \"parent\": \"room\", \"shape\": ")
                    .append(PrefabFiles.inline(part.shape())).append(", \"position\": [").append(part.at().x)
                    .append(", ").append(part.at().y).append(", ").append(part.at().z).append("], \"rotation\": [")
                    .append(q.getYaw()).append(", 0, 0] }");
        }
        MapDocument map = new MapDocument("test",
                new JsonReader().parse("{ \"version\": 6, \"objects\": [" + json + "] }"));
        MapDocument.State before = map.state();
        int east = before.items().stream().filter(i -> i.name().equals("wall-east")).findFirst().orElseThrow()
                .number();
        PoseChange out = new PoseChange(new Vector3(2f, 0f, 0f), new Quaternion(), new Vector3(1f, 1f, 1f),
                new Quaternion(), new Vector3(), false);
        MapDocument.State after = RoomCorners.follow(before, MapDocument.transformed(before, List.of(east), out),
                List.of(east));
        Map<String, MapDocument.Item> now = after.items().stream()
                .collect(Collectors.toMap(MapDocument.Item::name, i -> i));
        spans(bounds(now.get("wall-east")), 8f, 0f, -4f, 8.2f, 3f, 4f);
        spans(bounds(now.get("wall-north")), -6.2f, 0f, -4.2f, 8.2f, 3f, -4f);
        spans(bounds(now.get("floor")), -6.2f, -0.2f, -4.2f, 8.2f, 0f, 4.2f);
        spans(bounds(now.get("wall-west")), -6.2f, 0f, -4f, -6f, 3f, 4f);
        // and the other two that meet in its corners
        int north = now.get("wall-north").number();
        PoseChange back = new PoseChange(new Vector3(0f, 0f, -1f), new Quaternion(), new Vector3(1f, 1f, 1f),
                new Quaternion(), new Vector3(), false);
        MapDocument.State last = RoomCorners.follow(after, MapDocument.transformed(after, List.of(north), back),
                List.of(north));
        now = last.items().stream().collect(Collectors.toMap(MapDocument.Item::name, i -> i));
        spans(bounds(now.get("wall-east")), 8f, 0f, -5f, 8.2f, 3f, 4f);
        spans(bounds(now.get("wall-west")), -6.2f, 0f, -5f, -6f, 3f, 4f);
    }

    private static BoundingBox bounds(MapDocument.Item item) {
        return LevelShape.read(MapDocument.value(item.json(), "shape"), "test", new ArrayList<>())
                .bounds(new BoundingBox()).mul(place(item));
    }
}
