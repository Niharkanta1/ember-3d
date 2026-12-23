package dev.ember3d.kit.selection;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.CameraPointerRays;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.GdxInputSource;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.render.Model;
import org.junit.jupiter.api.Test;

/** Choosing units (F3-145, criteria 1 and 2), and mouse and fingers (criterion 5) with real input events. */
class SelectionTest {

    static {
        GdxNativesLoader.load();
    }

    private static final String BINDINGS = """
            { "version": 1, "contexts": { "gameplay": {
                "actions": { "order": ["MOUSE_RIGHT"], "add": ["L_SHIFT"] }, "axes": {} } } }
            """;

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultInput input = new DefaultInput(time, events);
    private final GdxInputSource src = input.source();
    private final PerspectiveCamera camera = new PerspectiveCamera(50f, 1000f, 1000f);
    private final Selection selection = new Selection(world, events, 1);
    private final Orders orders = new Orders(world, events);
    private final SelectionControls controls;
    private int changes;
    private final GameLoop loop = new GameLoop(() -> 16_666_667L, time, phase -> {
        if (phase == Phase.INPUT) {
            input.beginFrame();
        } else if (phase == Phase.UPDATE) {
            controls().update();
        }
    }, 5);

    SelectionTest() {
        camera.position.set(0f, 20f, -20f);
        camera.direction.set(0f, -1f, 1f).nor();
        camera.up.set(0f, 1f, 1f).nor();
        camera.near = 0.1f;
        camera.far = 200f;
        camera.update();
        input.setScreenSize(1000f, 1000f);
        input.setPointerRays(new CameraPointerRays(camera).setViewport(0, 0, 1000, 1000));
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "input.json"));
        controls = new SelectionControls(world, input, time, camera, selection, orders);
        orders.on("tree", "gather");
        world.addSystem(orders);
        events.on(SelectionChanged.class, e -> changes++);
    }

    private SelectionControls controls() {
        return controls;
    }

    private int unit(String kind, int team, int priority, float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Team()).id = team;
        Selectable s = world.add(e, new Selectable());
        s.kind = kind;
        s.priority = priority;
        world.add(e, new Health());
        world.add(e, new OrderQueue());
        return e;
    }

    private int[] screen(float x, float y, float z) {
        Vector3 p = new Vector3(x, y, z).prj(camera.combined);
        return new int[] {Math.round((p.x + 1f) * 500f), Math.round((1f - p.y) * 500f)};
    }

    private Ray to(float x, float y, float z) {
        return new Ray(new Vector3(camera.position), new Vector3(x, y, z).sub(camera.position).nor());
    }

    private int[] chosen() {
        return selection.units().toArray();
    }

    @Test
    void aClickTakesTheOneInFront() {
        int front = unit("archer", 1, 2, 0f, -0.6f);
        int behind = unit("archer", 1, 2, 0f, 0.6f);
        int enemy = unit("archer", 2, 2, 5f, 0f);
        assertThat(selection.click(to(0f, 1.2f, 0f), false)).isTrue();   // the line passes through both
        assertThat(chosen()).containsExactly(front);
        assertThat(selection.click(to(0f, 1.7f, 0.6f), false)).isTrue();
        assertThat(chosen()).containsExactly(behind);
        assertThat(selection.click(to(5f, 1f, 0f), false)).isFalse();
        assertThat(chosen()).isEmpty();
        assertThat(selection.pick(to(5f, 1f, 0f), 0f)).isEqualTo(enemy);
        world.get(enemy, Selectable.class).hidden = true;
        assertThat(selection.pick(to(5f, 1f, 0f), 0f)).isEqualTo(World.NONE);
    }

    @Test
    void aFrameTakesThoseWhoseMiddleIsInIt() {
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                unit("archer", 1, 2, x * 1.5f, z * 1.5f);
            }
        }
        Rectangle r = new Rectangle(0.4f, 0.35f, 0.25f, 0.2f);
        int n = selection.frame(camera, r, false);
        int in = 0;
        for (int i = 0; i < world.family(Selectable.class).size(); i++) {
            int e = world.family(Selectable.class).entities().get(i);
            Vector3 p = world.transforms().getWorldPosition(e, new Vector3()).add(0f, 0.9f, 0f).prj(camera.combined);
            boolean inside = r.contains((p.x + 1f) / 2f, (1f - p.y) / 2f);
            assertThat(selection.units().contains(e)).isEqualTo(inside);
            in += inside ? 1 : 0;
        }
        assertThat(n).isEqualTo(in).isGreaterThan(4);
    }

    @Test
    void aFrameLeavesBuildingsOutUnlessThereAreNoOthers() {
        int house = unit("house", 1, 0, 0f, 0f);
        int worker = unit("worker", 1, 1, 1f, 1f);
        int soldier = unit("archer", 1, 2, 2f, 1f);
        unit("archer", 2, 2, -2f, 1f);
        Rectangle all = new Rectangle(0f, 0f, 1f, 1f);
        selection.frame(camera, all, false);
        assertThat(chosen()).containsExactly(soldier, worker);
        world.destroy(soldier);
        world.get(worker, Health.class).dead = true;
        assertThat(selection.size()).isZero();
        selection.frame(camera, all, false);
        assertThat(chosen()).containsExactly(house);
    }

    @Test
    void addingGroupsAndAllOfAKind() {
        int a = unit("archer", 1, 2, 0f, 0f);
        int b = unit("archer", 1, 2, 3f, 0f);
        int far = unit("archer", 1, 2, 300f, 0f);
        int w = unit("worker", 1, 1, -3f, 0f);
        selection.click(to(-3f, 1f, 0f), false);
        selection.click(to(3f, 1f, 0f), true);
        assertThat(chosen()).containsExactly(b, w);
        selection.saveGroup(3);
        selection.click(to(3f, 1f, 0f), true);   // chosen already: leaves
        assertThat(chosen()).containsExactly(w);
        assertThat(selection.clickKind(to(0f, 1f, 0f), camera, false, 0f)).isEqualTo(2);
        assertThat(chosen()).containsExactly(a, b).doesNotContain(far);
        world.destroy(b);
        unit("tree", -1, 0, 9f, 9f);   // may take the number of the dead one
        selection.loadGroup(3);
        assertThat(chosen()).containsExactly(w);
        assertThat(changes).isEqualTo(5);
    }

    private void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    private void press(int button, int[] at) {
        src.mouseMoved(at[0], at[1]);
        src.touchDown(at[0], at[1], 0, button);
        frames(2);
        src.touchUp(at[0], at[1], 0, button);
        frames(30);
    }

    @Test
    void aMouseDoesEverything() {
        int a = unit("archer", 1, 2, 0f, 0f);
        int b = unit("archer", 1, 2, 3f, 0f);
        int enemy = unit("archer", 2, 2, -4f, 4f);
        int[] from = screen(-1f, 0f, -2f);
        int[] to = screen(5f, 0f, 3f);
        src.touchDown(from[0], from[1], 0, Buttons.LEFT);
        frames(2);
        src.touchDragged(to[0], to[1], 0);
        frames(1);
        assertThat(controls.frame()).isNotNull();
        src.touchUp(to[0], to[1], 0, Buttons.LEFT);
        frames(1);
        assertThat(controls.frame()).isNull();
        assertThat(chosen()).containsExactly(a, b);

        press(Buttons.RIGHT, screen(6f, 0f, 6f));
        Order move = world.get(a, OrderQueue.class).now();
        assertThat(move.kind()).isEqualTo(Order.MOVE);
        assertThat(move.x()).isCloseTo(6f, org.assertj.core.api.Assertions.within(0.1f));
        assertThat(world.get(b, OrderQueue.class).now()).isSameAs(move);
        src.keyDown(Keys.SHIFT_LEFT);
        press(Buttons.RIGHT, screen(-4f, 1f, 4f));
        src.keyUp(Keys.SHIFT_LEFT);
        assertThat(world.get(a, OrderQueue.class).now()).isSameAs(move);
        assertThat(world.get(a, OrderQueue.class).waiting(0).target().entity(world)).isEqualTo(enemy);

        controls.arm(Order.ATTACK_MOVE);
        press(Buttons.LEFT, screen(0f, 0f, 8f));
        assertThat(world.get(a, OrderQueue.class).is(Order.ATTACK_MOVE)).isTrue();
        assertThat(controls.armed()).isNull();
        press(Buttons.LEFT, screen(0f, 0f, 8f));
        assertThat(chosen()).isEmpty();
    }

    @Test
    void fingersDoEverything() {
        controls.touch = true;
        int a = unit("archer", 1, 2, 0f, 0f);
        int b = unit("archer", 1, 2, 3f, 0f);
        int tree = unit("tree", -1, 0, -4f, 4f);
        press(Buttons.LEFT, screen(0f, 1f, 0f));
        assertThat(chosen()).containsExactly(a);
        press(Buttons.LEFT, screen(-4f, 1f, 4f));
        assertThat(world.get(a, OrderQueue.class).is("gather")).isTrue();
        assertThat(world.get(a, OrderQueue.class).now().target().entity(world)).isEqualTo(tree);

        int[] from = screen(-1f, 0f, -2f);
        int[] to = screen(5f, 0f, 3f);
        src.touchDown(from[0], from[1], 0, Buttons.LEFT);
        frames(3);
        src.touchDragged(to[0], to[1], 0);   // without a long press it is the camera's
        frames(2);
        assertThat(controls.frame()).isNull();
        src.touchUp(to[0], to[1], 0, Buttons.LEFT);
        frames(2);
        assertThat(chosen()).containsExactly(a);
        src.touchDown(from[0], from[1], 0, Buttons.LEFT);
        frames(40);
        src.touchDragged(to[0], to[1], 0);
        frames(2);
        src.touchUp(to[0], to[1], 0, Buttons.LEFT);
        frames(2);
        assertThat(chosen()).containsExactly(a, b);
    }

    @Test
    void ringsLieUnderTheSelectedAndNoOther() {
        world.addSystem(new SelectionRings(world, selection, controls, time, "ring", null));
        int one = world.create();
        world.add(one, new Transform()).teleport(3f, 1f, 2f);
        world.add(one, new Selectable());
        world.add(one, new Team()).id = 1;
        selection.set(one);
        world.runPhase(Phase.LATE, time);
        world.runPhase(Phase.LATE, time);
        IntArray rings = world.family(Model.class, Transform.class).entities();
        assertThat(rings.size).isEqualTo(1);
        int ring = rings.first();
        assertThat(world.get(ring, Model.class).visible).isTrue();
        assertThat(world.get(ring, Transform.class).position.x).isEqualTo(3f);
        selection.clear();
        world.runPhase(Phase.LATE, time);
        assertThat(world.get(ring, Model.class).visible).isFalse();
    }
}
