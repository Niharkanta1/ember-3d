package dev.ember3d.demo.fps;

import dev.ember3d.demo.shooter.DepotFight;
import dev.ember3d.demo.shooter.LevelPlay;

class DepotFightTest extends DepotFight {

    DepotFightTest() throws Exception {
        super(new FpsComponents());
    }

    @Override
    protected LevelPlay.Cast cast() {
        return FpsDemo.cast();
    }
}
