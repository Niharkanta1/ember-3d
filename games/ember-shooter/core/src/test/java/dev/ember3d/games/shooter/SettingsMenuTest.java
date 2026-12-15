package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.character.TwinStickControl;
import dev.ember3d.render.Lighting;
import dev.ember3d.save.SaveData;
import dev.ember3d.ui.Ui;
import dev.ember3d.ui.UiSkins;
import java.lang.reflect.Proxy;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The settings (F3-051) on a headless stage, used with keys alone. */
class SettingsMenuTest {

    final DefaultInput input = new DefaultInput(new TimeState(1f / 60f), new DefaultEventBus(true));
    final Map<AudioCategory, Float> volumes = new EnumMap<>(Map.of(AudioCategory.MASTER, 1f, AudioCategory.MUSIC, 1f,
            AudioCategory.SFX, 1f));
    final Audio audio = (Audio) Proxy.newProxyInstance(Audio.class.getClassLoader(), new Class<?>[] {Audio.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "volume":
                        return volumes.get(args[0]);
                    case "setVolume":
                        volumes.put((AudioCategory) args[0], (Float) args[1]);
                        return null;
                    case "play":
                        return 1L;
                    default:
                        throw new AssertionError(method.getName());
                }
            });
    final SaveData store = new SaveData();
    Ui ui;
    BitmapFont font;
    int changed;
    int closed;
    SettingsMenu menu;

    @BeforeEach
    void setUp() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.app = stub(Application.class);
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.graphics = stub(Graphics.class);
        input.setBindings(InputBindings.parse(ShooterGameTest.json("input.json"), "input.json"));
        input.pushContext("ui");
        font = new BitmapFont();
        ui = new Ui(stub(Batch.class), input);
        ui.setSkin(UiSkins.pixel(font), true);
        ui.layout(800f, 360f, 0, 0, 800, 360);
        menu = open(true);
    }

    @AfterEach
    void tearDown() {
        ui.dispose();
        font.dispose();
        Gdx.files = null;
        Gdx.app = null;
        Gdx.gl20 = null;
        Gdx.gl = null;
        Gdx.graphics = null;
    }

    /** Does nothing and returns defaults; the window is 800 x 360, a phone's shape. */
    @SuppressWarnings("unchecked")
    static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (method.getName().endsWith("Width")) {
                return 800;
            } else if (method.getName().endsWith("Height")) {
                return 360;
            }
            return r == int.class ? (Object) 0 : r == float.class ? (Object) 0f : r == long.class ? (Object) 0L
                    : r == boolean.class ? (Object) false : r == String.class ? "" : null;
        });
    }

    SettingsMenu open(boolean touch) {
        return SettingsMenu.open(new SettingsMenu.Parts(ui, input, audio, store, touch, null), () -> changed++,
                () -> closed++);
    }

    void key(int key) {
        input.source().keyDown(key);
        input.beginFrame();
        ui.act(1f / 60f);
        input.source().keyUp(key);
        input.beginFrame();
        ui.act(1f / 60f);
    }

    String item(int i) {
        return ((TextButton) menu.menu().getChild(i)).getText().toString();
    }

    @Test
    void volumesChangeWithTheKeysAndBackLeadsOut() {
        key(Keys.ENTER);   // Sound
        key(Keys.LEFT);
        key(Keys.LEFT);
        assertThat(volumes.get(AudioCategory.MASTER)).isEqualTo(0.8f);
        key(Keys.DOWN);
        key(Keys.LEFT);
        assertThat(volumes.get(AudioCategory.MUSIC)).isEqualTo(0.9f);
        assertThat(volumes.get(AudioCategory.SFX)).isEqualTo(1f);
        key(Keys.ESCAPE);
        assertThat(item(0)).isEqualTo("Sound");
        assertThat(closed).isZero();
        key(Keys.ESCAPE);
        assertThat(closed).isEqualTo(1);
        assertThat(ui.root().getChildren().size).as("its panel is gone").isZero();
    }

    @Test
    void shadowsAndAimHelpAreKeptAndApplied() {
        menu.menu().activate(2);   // Graphics
        assertThat(item(0)).isEqualTo("Resolution: 100%");
        key(Keys.ENTER);
        assertThat(item(0)).isEqualTo("Resolution: 75%");
        assertThat(GameSettings.read(store).resolution).isEqualTo(75);
        key(Keys.DOWN);
        assertThat(item(1)).isEqualTo("Shadows: high");
        key(Keys.ENTER);
        assertThat(item(1)).isEqualTo("Shadows: low");
        Lighting lighting = new Lighting();
        GameSettings.read(store).apply(lighting);
        assertThat(lighting.shadows).isTrue();
        assertThat(lighting.shadowMapSize).isEqualTo(512);
        key(Keys.ENTER);
        GameSettings.read(SaveData.parse(store.toJson())).apply(lighting);
        assertThat(lighting.shadows).isFalse();
        key(Keys.ESCAPE);

        menu.menu().activate(1);   // Controls
        key(Keys.ENTER);
        assertThat(item(0)).isEqualTo("Aim help: off");
        TwinStickControl stick = new TwinStickControl();
        GameSettings.read(store).apply(stick);
        assertThat(stick.snapStrength).isZero();
        key(Keys.ENTER);
        GameSettings.read(store).apply(stick);
        assertThat(stick.snapStrength).isEqualTo(0.5f);
        assertThat(changed).isEqualTo(5);
    }

    @Test
    void touchControlsAreOfferedOnTouchDevicesOnly() {
        menu.menu().activate(1);
        assertThat(menu.menu().size()).isEqualTo(4);
        ui.root().clearChildren();
        menu = open(false);
        menu.menu().activate(1);
        assertThat(menu.menu().size()).isEqualTo(3);
    }

    @Test
    void theKeysScreenListsBindingsThatExist() {
        menu.menu().activate(1);
        int before = ui.stage().getActors().size;
        menu.menu().activate(1);   // opening it reads every entry's inputs
        assertThat(ui.stage().getActors().size).isEqualTo(before + 1);
    }

    @Test
    void aBadStoredValueTakesTheDefault() {
        assertThat(GameSettings.read(new SaveData().set(GameSettings.SHADOWS, 9)).shadows).isEqualTo(2);
    }
}
