package dev.ember3d.demo.coop;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.ui.Ui;

/** Where people take their seats (F3-182): a card for each of four, the camera and the volume. */
final class LobbyScene extends Scene {

    private final CoopDemo.Options options;
    private final Label[] names = new Label[PlayerInputs.MOST];
    private final Label[] states = new Label[PlayerInputs.MOST];
    private Lobby lobby;
    private TextButton camera;
    private TextButton volume;

    LobbyScene(CoopDemo.Options options) {
        this.options = options;
    }

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        lobby = new Lobby(context.playerInputs());
        context.input().pushContext("lobby");   // also puts the sticks on the screen away
        Ui ui = ui();
        Table root = ui.root();
        Label title = new Label("Co-op", ui.skin());
        title.setFontScale(2f);
        root.add(title).padBottom(ui.dp(12f)).row();
        Table cards = new Table();
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            cards.add(card(seat)).width(ui.dp(145f)).height(ui.dp(120f)).pad(ui.dp(5f));
        }
        root.add(cards).row();
        root.add(new Label("Everybody ready: it begins. One may play alone.", ui.skin())).pad(ui.dp(10f)).row();
        Table buttons = new Table();
        camera = button("", () -> options.split = !options.split);
        volume = button("", () -> options.volume = options.volume <= 0.01f ? 1f : options.volume - 0.25f);
        TextButton touch = button("Play / ready", this::touched);
        buttons.add(touch).pad(ui.dp(5f)).minHeight(ui.dp(44f));
        buttons.add(camera).pad(ui.dp(5f)).minHeight(ui.dp(44f));
        buttons.add(volume).pad(ui.dp(5f)).minHeight(ui.dp(44f));
        root.add(buttons);
        show();
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }

    private Table card(int seat) {
        Ui ui = ui();
        names[seat] = new Label(CoopGame.NAMES[seat], ui.skin());
        names[seat].setColor(CoopGame.COLORS[seat]);
        states[seat] = new Label("", ui.skin());
        states[seat].setAlignment(Align.center);
        states[seat].setWrap(true);
        Table card = new Table();
        card.setBackground(ui.skin().getDrawable("panel"));
        card.add(names[seat]).pad(ui.dp(6f)).row();
        card.add(states[seat]).grow().pad(ui.dp(6f));
        return card;
    }

    private TextButton button(String text, Runnable action) {
        TextButton button = new TextButton(text, ui().skin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return button;
    }

    /** The button on the screen: whoever has keyboard, mouse and touch sits down, and then is ready. */
    private void touched() {
        PlayerInputs seats = context().playerInputs();
        int free = -1;
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            if (seats.isTaken(seat) && seats.device(seat) != InputDevice.GAMEPAD) {
                lobby.toggle(seat);
                return;
            }
            free = free < 0 && !seats.isTaken(seat) ? seat : free;
        }
        if (free >= 0) {
            seats.seat(free, InputDevice.KEYBOARD, 0);
        }
    }

    @Override
    protected void update(float delta) {
        if (context().input().justPressed("lobby_camera")) {
            options.split = !options.split;
        }
        if (lobby.update()) {
            context().scenes().replace(new CoopScene(options));
            return;
        }
        show();
    }

    private void show() {
        PlayerInputs seats = context().playerInputs();
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            set(states[seat], text(seats, seat));
            names[seat].getColor().a = seats.isTaken(seat) ? 1f : 0.4f;
        }
        set(camera.getLabel(), options.split ? "Camera: split" : "Camera: shared");
        set(volume.getLabel(), "Volume: " + Math.round(options.volume * 100f) + "%");
        context().audio().setVolume(AudioCategory.MASTER, options.volume);
    }

    private String text(PlayerInputs seats, int seat) {
        if (!seats.isTaken(seat)) {
            return context().input().touchControlsActive() ? "Start or Play\nto join" : "Start or Enter\nto join";
        }
        if (seats.isLost(seat)) {
            return "The gamepad\nis away";
        }
        String device = seats.device(seat) == InputDevice.GAMEPAD ? "Gamepad" : "Keyboard\nor touch";
        return device + "\n" + (lobby.isReady(seat) ? "READY" : seats.device(seat) == InputDevice.GAMEPAD
                ? "A: ready" : "Space: ready");
    }

    private static void set(Label label, String text) {
        if (!label.textEquals(text)) {
            label.setText(text);
        }
    }
}
