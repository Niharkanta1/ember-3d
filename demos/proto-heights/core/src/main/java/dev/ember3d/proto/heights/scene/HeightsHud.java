package dev.ember3d.proto.heights.scene;

import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.proto.heights.aim.AimMode;
import dev.ember3d.proto.heights.helper.HeightHelper;
import dev.ember3d.proto.heights.helper.HeightHelpers;
import dev.ember3d.ui.Ui;

/** The text in the top left corner: the aim mode, the helpers that are on, hits, misses and falls. */
final class HeightsHud {

    private static final float TEXT_SCALE = 0.7f;

    private final Label text;
    private final StringBuilder line = new StringBuilder();
    private String problem = "";

    HeightsHud(Ui ui) {
        text = new Label("", ui.skin());
        text.setAlignment(Align.left);
        text.setFontScale(TEXT_SCALE);   // small, so the view from above stays free on a phone
        Table panel = new Table();
        panel.setBackground(ui.skin().getDrawable("panel"));
        panel.add(text).pad(ui.dp(6f), ui.dp(10f), ui.dp(6f), ui.dp(10f));
        Table root = new Table();
        root.setFillParent(true);
        root.setTouchable(Touchable.disabled);
        root.top().left().add(panel).pad(ui.dp(8f));
        ui.stage().addActor(root);
    }

    /** A line that stays, for a map that cannot be played. */
    void showProblem(String message) {
        problem = message;
        text.setText(message);
    }

    void update(AimMode mode, HeightHelpers helpers, int hits, int misses, int falls) {
        if (!problem.isEmpty()) {
            return;
        }
        line.setLength(0);
        line.append("Aim (Tab, View, Aim button):  ").append(mode.label()).append('\n');
        line.append("Helpers (1 to 4): ");
        boolean first = true;
        for (HeightHelper helper : HeightHelper.values()) {
            if (helpers.isOn(helper)) {
                line.append(first ? "" : ",  ").append(helper.label());
                first = false;
            }
        }
        if (first) {
            line.append("none");
        }
        line.append('\n').append("Hits ").append(hits).append("    misses ").append(misses)
                .append("    falls ").append(falls);
        text.setText(line);
    }
}
