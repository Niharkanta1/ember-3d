package dev.ember3d.demo.tps;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.demo.shooter.LevelPlay;

/** Grenades of the script that plays (F3-164): at heavies, whose shield stops its shots. */
final class ScriptThrows {

    private static final float NEAREST = 7f;
    private static final float FARTHEST = 17f;

    private static final Vector3 EYE = new Vector3();

    private ScriptThrows() {
    }

    static void update(DockPlay play, boolean may, Runnable threw) {
        if (!may || play.grenadesLeft == 0) {
            return;
        }
        LevelPlay level = play.level;
        for (int i = 0; i < level.soldiers.alive(); i++) {
            int e = level.soldiers.get(i);
            Vector3 there = level.at(e);
            float far = there.dst(level.at(level.player));
            if (play.shields.isBearer(e) && far > NEAREST && far < FARTHEST
                    && level.sees(EYE.set(level.at(level.player)).add(0f, 1.5f, 0f), e)) {
                play.grenadesLeft--;
                play.grenades.throwAt(level.player, there);
                threw.run();
                return;
            }
        }
    }
}
