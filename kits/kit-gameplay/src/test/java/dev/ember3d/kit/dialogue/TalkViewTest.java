package dev.ember3d.kit.dialogue;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.InputNames;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.ui.Ui;
import dev.ember3d.ui.UiSkins;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A whole conversation on the screen, by keys, by gamepad and by touch (F3-132, criterion 1). */
class TalkViewTest {

    private static final String BINDINGS = """
            { "version": 1, "contexts": {
                "gameplay": { "actions": { "interact": ["E"] } },
                "ui": { "actions": { "ui_confirm": ["ENTER", "PAD_A"], "ui_back": ["ESCAPE"] },
                        "axes": { "ui_nav": { "left": ["LEFT"], "right": ["RIGHT"], "up": ["UP", "PAD_UP"],
                                              "down": ["DOWN", "PAD_DOWN"] } } } } }
            """;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final DefaultInput input = new DefaultInput(new TimeState(1f / 60f), events);
    final float[] pad = new float[InputNames.PAD_COUNT];
    BitmapFont font;
    Ui ui;
    Talks talks;
    TalkView view;
    int player;
    int guard;

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, int number) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return method.getName().endsWith("Height") ? (Object) 180
                    : r == int.class ? (Object) number : r == float.class ? (Object) 0f : r == boolean.class
                    ? (Object) false : r == long.class ? (Object) 0L : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        });
    }

    @BeforeEach
    void setUp() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = stub(Graphics.class, 320);
        Gdx.gl20 = stub(GL20.class, 0);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class, 0);
        input.setBindings(InputBindings.parse(new JsonReader().parse(BINDINGS), "test.json"));
        input.setGamepadSource(values -> {
            System.arraycopy(pad, 0, values, 0, values.length);
            return "Pad";
        });
        font = new BitmapFont();
        ui = new Ui(stub(Batch.class, 0), input);
        ui.setSkin(UiSkins.pixel(font), true);
        ui.layout(320f, 180f, 0, 0, 320, 180);
        talks = new Talks(world, new Stories().put("ink.test", "test.ink.json").assets, events, null, input,
                new WorldFlags(events));
        world.addSystem(talks);
        view = new TalkView(ui, talks, events);
        player = world.create();
        world.add(player, new Transform());
        guard = world.create();
        world.add(guard, new Transform());
        world.add(guard, new Talker()).story = "ink.test";
        world.get(guard, Talker.class).name = "guard";
    }

    @AfterEach
    void tearDown() {
        ui.dispose();
        font.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            input.beginFrame();
            ui.act(1f / 60f);
        }
    }

    private void press(boolean onPad, int key, String button) {
        int index = InputNames.PAD_NAMES.indexOf(button);
        if (onPad) {
            pad[index] = 1f;
        } else {
            input.source().keyDown(key);
        }
        frames(1);
        if (onPad) {
            pad[index] = 0f;
        } else {
            input.source().keyUp(key);
        }
        frames(1);
    }

    private void play(boolean onPad) {
        talks.start(player, guard);
        frames(3);
        assertThat(view.isShown()).isTrue();
        assertThat(view.box().isComplete()).as("the text runs in").isFalse();
        assertThat(view.box().hasChoices()).isFalse();
        press(onPad, Keys.ENTER, "PAD_A");
        assertThat(view.box().shownText()).isEqualTo("Halt! Who goes there?");
        assertThat(view.box().hasChoices()).isTrue();
        assertThat(talks.current().choices()).as("the key that completed the line chose nothing").hasSize(2);
        press(onPad, Keys.DOWN, "PAD_DOWN");
        press(onPad, Keys.ENTER, "PAD_A");
        assertThat(view.box().text()).isEqualTo("Very well...");
        press(onPad, Keys.ENTER, "PAD_A");
        press(onPad, Keys.ENTER, "PAD_A");
        assertThat(view.box().text()).isEqualTo("You have 1 gold left.");
        press(onPad, Keys.ENTER, "PAD_A");
        press(onPad, Keys.ENTER, "PAD_A");
        assertThat(talks.current()).isNull();
        assertThat(view.isShown()).isFalse();
    }

    @Test
    void byKeys() {
        play(false);
    }

    @Test
    void byGamepad() {
        play(true);
    }

    private void tap(Actor actor) {
        ((WidgetGroup) view.box().getParent()).validate();   // as drawing does
        Vector2 at = actor.localToStageCoordinates(new Vector2(actor.getWidth() / 2f, actor.getHeight() / 2f));
        ui.stage().stageToScreenCoordinates(at);
        ui.inputProcessor().touchDown((int) at.x, (int) at.y, 0, 0);
        ui.inputProcessor().touchUp((int) at.x, (int) at.y, 0, 0);
        frames(1);
    }

    @Test
    void byTouch() {
        talks.start(player, guard);
        frames(3);
        tap(view.box());
        assertThat(view.box().hasChoices()).isTrue();
        frames(1);
        tap(ui.activeMenu().getChildren().first());
        assertThat(view.box().text()).isEqualTo("Hello, traveller. You may pass.");
        tap(view.box());
        tap(view.box());
        assertThat(view.box().text()).isEqualTo("You have 3 gold left.");
        tap(view.box());
        tap(view.box());
        assertThat(view.isShown()).isFalse();
    }

    @Test
    void backDoesNotEndIt() {
        talks.start(player, guard);
        press(false, Keys.ESCAPE, "PAD_B");
        assertThat(talks.current()).isNotNull();
        talks.current().end();
        assertThat(view.isShown()).isFalse();
        view.remove();
        talks.start(player, guard);
        assertThat(view.isShown()).isFalse();
    }
}
