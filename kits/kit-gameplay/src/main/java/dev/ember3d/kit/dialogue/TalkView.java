package dev.ember3d.kit.dialogue;

import com.badlogic.gdx.scenes.scene2d.ui.Container;
import dev.ember3d.core.PublicApi;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.input.Input;
import dev.ember3d.ui.DialogueBox;
import dev.ember3d.ui.Ui;

/**
 * Shows the conversations of {@link Talks} in a {@link DialogueBox} at the bottom of the screen (F3-132): the text runs
 * in, {@code ui_confirm}, a click or a touch shows all of it and then goes on, and choices are a list. {@code ui_back}
 * walks away where the story allows it. Make one for each scene, after its other widgets, so that it lies over them.
 */
@PublicApi
public final class TalkView {

    /** Of the screen's width, and at most so many units; and the least height. */
    private static final float WIDTH = 0.9f;
    private static final float WIDEST = 560f;
    private static final float HEIGHT = 84f;

    private final Ui ui;
    private final Talks talks;
    private final DialogueBox box;
    private final Container<DialogueBox> place;
    private final Subscription lines;
    private final Subscription ends;

    public TalkView(Ui ui, Talks talks, EventBus events) {
        this.ui = ui;
        this.talks = talks;
        box = new DialogueBox(ui);
        box.setOnAdvance(() -> {
            if (talks.current() != null) {
                talks.current().next();
            }
        });
        place = new Container<>(box) {
            @Override
            public void act(float delta) {
                fit();
                super.act(delta);
                answer();
            }
        };
        place.setFillParent(true);
        place.bottom();
        place.setVisible(false);
        ui.stage().addActor(place);
        lines = events.on(TalkLine.class, line -> show());
        ends = events.on(TalkEnded.class, over -> place.setVisible(false));
    }

    /** The box, to change its text speed, look or keys. */
    public DialogueBox box() {
        return box;
    }

    /** Whether a conversation is on the screen. */
    public boolean isShown() {
        return place.isVisible();
    }

    /** Takes it off the screen for good, when the scene lives on without conversations. */
    public void remove() {
        lines.cancel();
        ends.cancel();
        place.remove();
    }

    private void show() {
        Talk talk = talks.current();
        if (talk != null) {
            box.show(talk.speaker(), null, talk.text());
            place.setVisible(true);
        }
    }

    private void fit() {
        float bottom = 8f + ui.safeInsets().bottom();
        place.width(Math.min(WIDEST, ui.width() * WIDTH)).minHeight(HEIGHT).padBottom(bottom);
    }

    /** The choices come when the line is all there; walking away is asked for each frame. */
    private void answer() {
        Talk talk = talks.current();
        if (talk == null || !place.isVisible()) {
            return;
        }
        if (box.isComplete() && !box.hasChoices() && !talk.choices().isEmpty()) {
            box.showChoices(talk.choices(), talk::choose);
        }
        Input input = ui.input();
        if (talk.canLeave() && input != null && input.hasAction("ui_back") && input.justPressed("ui_back")) {
            talk.end();
        }
    }
}
