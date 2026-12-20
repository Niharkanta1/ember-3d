package dev.ember3d.spike.s304;

import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.core.Log;

/** Runs the spike one step a frame after a short warm-up and shows the results as they come. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    /** Frames left before the first step, so that loading is over. */
    private int warmUp = 60;
    private Runs runs;
    private Label caption;
    private final StringBuilder results = new StringBuilder();
    private long last;

    @Override
    protected void enter(EngineContext context) {
        caption = new Label("S3-04: starting...", ui().skin());
        caption.setAlignment(Align.topLeft);
        caption.setWrap(true);
        caption.setFontScale(0.5f);
        Table root = new Table();
        root.setFillParent(true);
        root.top().left().add(caption).growX().pad(ui().dp(6f));
        root.setTouchable(Touchable.disabled);
        ui().stage().addActor(root);
        runs = new Runs(this::report);
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
        caption.setText(results);
    }

    @Override
    protected void update(float delta) {
        long now = System.nanoTime();
        double frame = last == 0 ? 0 : (now - last) / 1e6;
        last = now;
        if (warmUp > 0) {
            warmUp--;
            return;
        }
        if (!runs.done()) {
            runs.frame(frame);
            if (runs.crowd() == null) {
                last = 0;   // steps of the bench are long on purpose; the next frame is not measured
            }
        }
    }
}
