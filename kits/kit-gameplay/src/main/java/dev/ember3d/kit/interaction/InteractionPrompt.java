package dev.ember3d.kit.interaction;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.Input;
import dev.ember3d.ui.RebindMenu;
import java.util.List;

/**
 * The prompt above the focused interactable (F3-047): the action's key for the device in use (none while the touch
 * controls are shown, where the "Use" button is the key) and the interactable's prompt, translated when it is an i18n
 * key. For several players make one for each with their seat's input ({@code seats.input(1)}, F3-180): it shows their
 * device's keys. Add it to the stage and call {@link #update} each frame after the camera moved.
 */
@PublicApi
public final class InteractionPrompt extends Table {

    private final Input input;
    private final Strings strings;
    private final Label label;
    private final Vector3 at = new Vector3();
    private final Vector2 screen = new Vector2();
    private String shown = "";
    private String action = "";
    private String prompt = "";
    private String key = "";
    private int percent = -1;

    /** @param strings translations for prompts that are i18n keys, or null */
    public InteractionPrompt(Skin skin, Input input, Strings strings) {
        this.input = input;
        this.strings = strings;
        label = new Label("", skin);
        label.setAlignment(Align.center);
        setBackground(skin.getDrawable("panel"));
        add(label).pad(4f, 10f, 4f, 10f);
        setTouchable(Touchable.disabled);
        setVisible(false);
    }

    /** Places and fills the prompt for {@code actor}'s focus, or hides it. */
    public void update(World world, Camera camera, int actor) {
        Interactor in = world.isAlive(actor) ? world.get(actor, Interactor.class) : null;
        if (in == null || in.focus == World.NONE || !world.isAlive(in.focus)) {
            setVisible(false);
            return;
        }
        Interactable target = world.get(in.focus, Interactable.class);
        Stage stage = getStage();
        if (target == null || stage == null) {
            setVisible(false);
            return;
        }
        String keyNow = input.touchControlsActive() ? "" : keyLabel(input.actionInputs(in.action),
                input.gamepadConnected());
        int percentNow = target.holdSeconds > 0f && in.hold > 0f ? Math.round(in.hold * 100f) : -1;
        if (!in.action.equals(action) || !target.prompt.equals(prompt) || !keyNow.equals(key)
                || percentNow != percent) {
            action = in.action;
            prompt = target.prompt;
            key = keyNow;
            percent = percentNow;
            String text = strings != null && strings.has(prompt) ? strings.get(prompt) : prompt;
            text = key.isEmpty() ? text : key + "  " + text;
            if (percent >= 0) {
                text = text + "  " + percent + "%";
            }
            if (!text.equals(shown)) {
                shown = text;
                label.setText(text);
                pack();
            }
        }
        world.transforms().getWorldPosition(in.focus, at);
        at.y += target.promptHeight;
        float sw = stage.getViewport().getScreenWidth();
        float sh = stage.getViewport().getScreenHeight();
        camera.project(at, 0f, 0f, sw, sh);
        if (at.z < 0f || at.z > 1f) {
            setVisible(false);   // behind the camera
            return;
        }
        stage.screenToStageCoordinates(screen.set(at.x, sh - at.y));
        setPosition(Math.round(screen.x - getWidth() / 2f), Math.round(screen.y));
        setVisible(true);
    }

    /**
     * The key to show for an action: the first gamepad input when a gamepad is connected, otherwise the first keyboard
     * or mouse input, as {@link RebindMenu#label} names it; empty when there is none.
     */
    public static String keyLabel(List<String> inputs, boolean gamepad) {
        for (String name : inputs) {
            if (name.startsWith("PAD_") == gamepad) {
                return RebindMenu.label(name);
            }
        }
        return "";
    }
}
