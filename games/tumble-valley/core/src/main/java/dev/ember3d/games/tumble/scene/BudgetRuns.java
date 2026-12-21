package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.graphics.Camera;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.save.SaveVersionException;
import dev.ember3d.games.tumble.save.ValleySave;
import dev.ember3d.games.tumble.save.ValleyState;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.physics.Physics;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.Renderer;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.List;
import java.util.function.Supplier;

/**
 * A {@link DevRun} under way (F3-094): its pilot steers the salvager each frame and the {@link BudgetMeter} counts the
 * frames the pilot says count; at the end a save of the game is timed (made, encoded and written as text, then parsed,
 * decoded and its flags loaded; the store's file is not written, so the player's save is not touched) and the summary
 * is logged under {@code budget}.
 */
final class BudgetRuns {

    private final DevRun run;
    private final GraphicsLevel level;
    private final BudgetMeter meter;
    private final RunPilot pilot;
    private final ValleyWorld valley;
    private final Physics physics;
    private final ValleyFoes foes;
    private final Renderer renderer;
    private final Supplier<ValleyState> state;
    private final ValleySave saves;
    private boolean done;

    BudgetRuns(DevRun run, BudgetMeter meter, RunPilot pilot, ValleyWorld valley, Physics physics, ValleyFoes foes,
            Renderer renderer, Supplier<ValleyState> state, ValleySave saves) {
        this.run = run;
        this.level = renderer.graphicsLevel();
        this.meter = meter;
        this.pilot = pilot;
        this.valley = valley;
        this.physics = physics;
        this.foes = foes;
        this.renderer = renderer;
        this.state = state;
        this.saves = saves;
        valley.resetWorstStep();
        meter.start();
        BudgetMeter.LOG.info("Run " + run.kind().id() + " at " + level + (run.minutes() > 0f
                ? " for " + run.minutes() + " min" : "") + " of seed " + valley.seed());
    }

    /** The pilot of a run's kind; the walk's is a system of the world as well. */
    static RunPilot pilot(DevRun run, World world, ValleyWorld valley, ValleyFoes foes, SalvagerKit kit, int player,
            Camera camera) {
        return switch (run.kind()) {
            case WALK -> {
                WalkPilot walk = new WalkPilot(world, valley, player);
                world.addSystem(walk);
                yield walk;
            }
            case FIGHTS -> new FightPilot(world, valley, foes.enemies(), kit.arsenal(), player, run.minutes());
            case BOSS -> new BossPilot(world, foes.boss(), kit.arsenal(), player);
            case STILL -> new StillPilot(world, valley, camera, player, run.minutes());
        };
    }

    /** Each frame after the scene's update; true once, when the run has ended. */
    boolean frame(float delta) {
        if (done) {
            return false;
        }
        boolean ended = pilot.update(delta);
        meter.setMeasuring(pilot.measuring());
        meter.areaStep(valley.updateStepMillis(), valley.updateStepName());
        int enemies = foes.enemies().fights().alive() + (foes.boss().begun() && !foes.boss().defeated() ? 1 : 0);
        meter.frame(physics.awakeCount(), foes.ragdolls().activeCount(), enemies, renderer.renderCallsLastFrame(),
                renderer.culledLastFrame());
        if (!ended) {
            return false;
        }
        done = true;
        meter.setMeasuring(false);
        timeSave();
        List<String> lines = meter.report(run, level, pilot.outcome(), valley.worstSteps());
        for (String line : lines) {
            BudgetMeter.LOG.info(line);
        }
        if (run.keep() != null) {
            try {
                run.keep().accept(lines);
            } catch (RuntimeException e) {
                BudgetMeter.LOG.warn("Could not keep the run's lines: " + e.getMessage());
            }
        }
        return true;
    }

    private void timeSave() {
        long t0 = System.nanoTime();
        String json = ValleySave.encode(state.get()).toJson();
        long t1 = System.nanoTime();
        try {
            ValleyState back = saves.decode(SaveData.parse(json));
            new WorldFlags(null).load(back.flags());
        } catch (SaveVersionException | RuntimeException e) {
            BudgetMeter.LOG.warn("The timed save could not be read back: " + e.getMessage());
        }
        long t2 = System.nanoTime();
        meter.saving(json.length(), (t1 - t0) / 1e6f, (t2 - t1) / 1e6f);
    }
}
