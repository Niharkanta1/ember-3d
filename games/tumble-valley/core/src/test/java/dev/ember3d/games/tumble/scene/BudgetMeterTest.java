package dev.ember3d.games.tumble.scene;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GraphicsLevel;
import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** F3-094's meter: the summary line as the spec's worked example, and the budgets it finds missed. */
class BudgetMeterTest {

    private final float[] delta = {1f / 60f};

    private void graphics() {
        Gdx.graphics = (Graphics) Proxy.newProxyInstance(Graphics.class.getClassLoader(),
                new Class<?>[] {Graphics.class}, (proxy, method, args) -> method.getName().equals("getDeltaTime")
                        ? (Object) delta[0] : method.getReturnType() == int.class ? (Object) 0 : null);
    }

    @AfterEach
    void clear() {
        Gdx.graphics = null;
    }

    @Test
    void aRunWithinItsBudgetsSaysSo() {
        graphics();
        BudgetMeter meter = new BudgetMeter(new World(true), () -> 9f);
        meter.start();
        meter.setMeasuring(true);
        delta[0] = 0.675f;   // the loading before the first frame
        meter.frame(80, 2, 24, 140, 300);
        delta[0] = 1f / 60f;
        for (int i = 0; i < 600; i++) {
            meter.frame(80, 2, 24, 140, 300);
        }
        meter.setMeasuring(false);
        meter.frame(999, 9, 99, 999, 999);   // not counted
        meter.saving(800, 0.4f, 1.2f);
        ObjectFloatMap<String> steps = new ObjectFloatMap<>();
        steps.put("heights", 1.1f);
        steps.put("scatter", 1.8f);
        List<String> lines = meter.report(new DevRun(DevRun.Kind.WALK, null, false, 0f), GraphicsLevel.MEDIUM,
                "walk reached the arena", steps);
        assertThat(lines.get(0)).startsWith("walk, MEDIUM: frames 16.7 / 16.7 / 0.0% / 17 ms; physics 0.00 / 0.00 ms;"
                + " area steps <= 1.80 ms; calls <= 140; memory");
        assertThat(lines.get(1)).contains("0 of 600 missed at 60 Hz (0.00%)", "work 9.0 / 9.0 / 9.0 ms");
        assertThat(lines.get(2)).contains("600 frames", "moving bodies <= 80", "ragdolls <= 2", "enemies <= 24",
                "save 800 bytes in 0.40 ms, loaded in 1.20 ms");
        assertThat(lines.get(3)).endsWith("all met");
    }

    @Test
    void missedBudgetsAreNamed() {
        graphics();
        BudgetMeter meter = new BudgetMeter(new World(true), () -> 9f);
        meter.start();
        meter.setMeasuring(true);
        delta[0] = 0.025f;
        for (int i = 0; i < 101; i++) {
            meter.frame(200, 4, 30, 300, 0);
        }
        delta[0] = 0.08f;
        meter.frame(0, 0, 0, 0, 0);
        meter.saving(800, 7f, 60f);
        ObjectFloatMap<String> steps = new ObjectFloatMap<>();
        steps.put("mesh", 2.5f);
        String missed = meter.report(new DevRun(DevRun.Kind.FIGHTS, null, false, 0f), GraphicsLevel.MEDIUM, "",
                steps).get(3);
        assertThat(missed).contains("frame median", "frames over 20 ms", "worst frame", "area step", "moving bodies",
                "ragdolls", "enemies", "render calls", "save", "load").doesNotContain("physics median");
    }
}
