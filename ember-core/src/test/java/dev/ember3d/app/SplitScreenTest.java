package dev.ember3d.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.DefaultPlayerInputs;
import dev.ember3d.input.internal.GamepadList;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.internal.GdxRenderer;
import dev.ember3d.testing.Garbage;
import dev.ember3d.ui.Insets;
import dev.ember3d.ui.Ui;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A part of the window for each seat (F3-181), without a GPU; what it draws is in demo-coop's pictures. */
class SplitScreenTest {

    private GdxRenderer renderer;
    private RenderViews views;
    private DefaultPlayerInputs seats;
    private Ui ui;
    private SplitScreen split;
    private RenderView pointed;
    private final List<Object> ears = new ArrayList<>();

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        Batch batch = HeadlessGdx.stub(Batch.class);
        renderer = new GdxRenderer(QualityTier.LOW_POLY, new Color(Color.BLACK), batch);
        renderer.resize(1280, 720);
        views = renderer.views();
        TimeState time = new TimeState(1f / 60f);
        DefaultEventBus events = new DefaultEventBus(false);
        DefaultInput input = new DefaultInput(time, events);
        seats = new DefaultPlayerInputs(time, events, input);
        seats.setGamepads(new GamepadList() {
            @Override
            public int refresh() {
                return 4;
            }

            @Override
            public String id(int gamepad) {
                return "pad " + gamepad;
            }

            @Override
            public String name(int gamepad) {
                return "Pad";
            }

            @Override
            public void read(int gamepad, float[] values) {
            }
        });
        Audio audio = (Audio) Proxy.newProxyInstance(Audio.class.getClassLoader(), new Class<?>[] {Audio.class},
                (proxy, method, args) -> {
                    ears.clear();
                    if (args != null) {
                        ears.addAll(List.of((Object[]) args[0]));
                    }
                    return null;
                });
        ui = new Ui(batch, input);
        ui.layout(640f, 360f, 0, 0, 1280, 720);
        split = new SplitScreen(views, seats, audio, ui, view -> pointed = view);
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
    }

    private void sit(int... who) {
        for (int seat : who) {
            seats.seat(seat, InputDevice.GAMEPAD, seat);
        }
        split.update();
    }

    private Rectangle part(int seat) {
        return split.getPart(seat, new Rectangle());
    }

    private Rectangle pixels(int seat) {
        return split.view(seat).getArea(new Rectangle());
    }

    @Test
    void oneOrNobodyHasTheWholeWindow() {
        assertThat(views.size()).isEqualTo(1);
        assertThat(split.view(0)).isNull();
        sit(0);
        assertThat(split.view(0)).isSameAs(views.main());
        assertThat(pixels(0)).isEqualTo(new Rectangle(0f, 0f, 1280f, 720f));
        assertThat(split.camera(0)).isSameAs(renderer.camera());
        assertThat(ears).containsExactly(split.camera(0));
        assertThatThrownBy(() -> split.camera(4)).hasMessage("Seats are 0 to 3, not 4");
    }

    @Test
    void twoAreSideBySideOrOneAboveTheOther() {
        sit(0, 1);
        assertThat(part(0)).isEqualTo(new Rectangle(0f, 0f, 0.5f, 1f));
        assertThat(part(1)).isEqualTo(new Rectangle(0.5f, 0f, 0.5f, 1f));
        assertThat(split.view(1).camera()).isSameAs(split.camera(1));
        assertThat(ears).containsExactly(split.camera(0), split.camera(1));
        renderer.resize(800, 600);   // the window has changed
        assertThat(pixels(1)).isEqualTo(new Rectangle(400f, 0f, 400f, 600f));
        split.setLayout(SplitLayout.STACKED).update();
        assertThat(pixels(0)).as("the first is above").isEqualTo(new Rectangle(0f, 300f, 800f, 300f));
        assertThat(pixels(1)).isEqualTo(new Rectangle(0f, 0f, 800f, 300f));
        assertThat(views.size()).isEqualTo(2);
    }

    @Test
    void peopleComeAndGo() {
        sit(0, 1, 2, 3);
        assertThat(part(0)).isEqualTo(new Rectangle(0f, 0.5f, 0.5f, 0.5f));
        assertThat(part(1)).isEqualTo(new Rectangle(0.5f, 0.5f, 0.5f, 0.5f));
        assertThat(part(2)).isEqualTo(new Rectangle(0f, 0f, 0.5f, 0.5f));
        assertThat(part(3)).isEqualTo(new Rectangle(0.5f, 0f, 0.5f, 0.5f));
        assertThat(views.size()).isEqualTo(4);
        seats.leave(0);
        split.update();
        assertThat(views.main().isEnabled()).isFalse();
        assertThat(part(1)).isEqualTo(new Rectangle(0f, 0.5f, 0.5f, 0.5f));
        assertThat(ears).hasSize(3);
        seats.leave(1);
        seats.leave(3);
        split.update();
        assertThat(views.size()).isEqualTo(2);
        assertThat(pixels(2)).isEqualTo(new Rectangle(0f, 0f, 1280f, 720f));
        sit(0);
        assertThat(views.main().isEnabled()).isTrue();
        assertThat(part(0)).isEqualTo(new Rectangle(0f, 0f, 0.5f, 1f));
        split.dispose();
        split.dispose();
        assertThat(views.size()).isEqualTo(1);
        assertThat(views.main().getArea(new Rectangle())).isEqualTo(new Rectangle(0f, 0f, 1280f, 720f));
        assertThat(ears).isEmpty();
        assertThatThrownBy(split::update).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void partsForFiguresOfAScript() {
        split.setPeople(3).update();
        assertThat(views.size()).isEqualTo(3);
        assertThat(part(2)).isEqualTo(new Rectangle(0f, 0f, 0.5f, 0.5f));
        split.setPeople(-1).update();
        assertThat(views.size()).isEqualTo(1);
        assertThatThrownBy(() -> split.setPeople(5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onePictureForAll() {
        sit(0, 1);
        split.setSplit(false).update();
        assertThat(views.size()).isEqualTo(1);
        assertThat(views.main().getScreen(new Rectangle())).isEqualTo(new Rectangle(0f, 0f, 1f, 1f));
        assertThat(split.view(1)).isNull();
        assertThat(ears).as("the renderer's camera hears").isEmpty();
        assertThat(part(1)).as("where the HUD goes").isEqualTo(new Rectangle(0.5f, 0f, 0.5f, 1f));
    }

    @Test
    void theHudLiesOverThePartAndSmaller() {
        sit(0, 1);
        Table hud = split.ui(1);
        assertThat(split.ui(1)).isSameAs(hud);
        assertThat(hud.getX()).isEqualTo(320f);
        float scale = (float) Math.sqrt(0.5);
        assertThat(hud.getScaleX()).isEqualTo(scale);
        assertThat(hud.getWidth() * scale).isEqualTo(320f, org.assertj.core.api.Assertions.within(0.01f));
        ui.setScreenMetrics(new Insets(10f, 0f, 20f, 4f), 1f, 2f);
        split.setUiScale(1f).update();
        assertThat(hud.getWidth()).as("without the notch on the right").isEqualTo(300f);
        assertThat(hud.getY()).isEqualTo(4f);
        assertThat(hud.localToStageCoordinates(new Vector2(300f, 0f)).x).isEqualTo(620f);
        ui.setScreenMetrics(Insets.NONE, 1f, 2f);
        split.setLayout(SplitLayout.STACKED).update();
        assertThat(hud.getY() + hud.getHeight()).isEqualTo(180f);
        seats.leave(1);
        split.update();
        assertThat(hud.isVisible()).isFalse();
        split.dispose();
        assertThat(hud.getStage()).isNull();
    }

    @Test
    void thePointerIsOfThePartOfWhoHasTheMouse() {
        seats.seat(0, InputDevice.GAMEPAD, 0);
        seats.seat(1, InputDevice.KEYBOARD, 0);
        split.update();
        assertThat(pointed).isSameAs(split.view(1));
        split.setSplit(false).update();
        assertThat(pointed).isNull();
    }

    @Test
    void theWindowOpensRoundEachInTheirPartAndRoundAllInOne() {
        SeeThroughWindow main = renderer.seeThrough();
        main.setEnabled(true).setRadius(0.2f).setStyle(SeeThroughWindow.Style.CUT);
        sit(0, 1);
        split.setFocus(0, 1f, 1f, 1f);
        split.setFocus(1, 5f, 1f, 1f);
        split.update();
        SeeThroughWindow second = split.view(1).seeThrough();
        assertThat(second).isNotSameAs(main);
        assertThat(second.isEnabled()).isTrue();
        assertThat(second.radius()).isEqualTo(0.2f);
        assertThat(second.style()).isEqualTo(SeeThroughWindow.Style.CUT);
        assertThat(second.getFocus(new Vector3())).isEqualTo(new Vector3(5f, 1f, 1f));
        assertThat(main.focusCount()).isEqualTo(1);
        split.setSplit(false).update();
        assertThat(main.focusCount()).isEqualTo(2);
        assertThat(main.getFocus(1, new Vector3())).isEqualTo(new Vector3(5f, 1f, 1f));
        seats.leave(0);
        split.update();
        assertThat(main.focusCount()).isEqualTo(1);
        assertThat(main.getFocus(new Vector3())).isEqualTo(new Vector3(5f, 1f, 1f));
    }

    @Test
    void anUpdateMakesNoGarbage() {
        sit(0, 1, 2, 3);
        for (int i = 0; i < 4; i++) {
            split.ui(i);
        }
        Runnable work = () -> {
            split.setFocus(1, 1f, 2f, 3f);
            split.update();
        };
        Garbage.fewest(1, 10_000, work);
        assertThat(Garbage.fewest(4, 1_000, work)).isZero();
    }
}
