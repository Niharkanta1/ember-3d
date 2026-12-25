package dev.ember3d.demo.fps;

import dev.ember3d.demo.shooter.DepotWalk;
import dev.ember3d.demo.shooter.LevelPlay;

class DepotTest extends DepotWalk {

    DepotTest() throws Exception {
        super(new FpsComponents());
    }

    @Override
    protected LevelPlay.Cast cast() {
        return FpsDemo.cast();
    }
}
