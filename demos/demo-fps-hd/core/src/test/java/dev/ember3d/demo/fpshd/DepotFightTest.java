package dev.ember3d.demo.fpshd;

import dev.ember3d.demo.shooter.DepotFight;
import dev.ember3d.demo.shooter.LevelPlay;

/** The test of demo-fps with this demo's level, people and weapons (F3-165, criterion 1). */
class DepotFightTest extends DepotFight {

    DepotFightTest() throws Exception {
        super(new FpsHdComponents());
    }

    @Override
    protected LevelPlay.Cast cast() {
        return new Loadout(world, prefabs, PlayerView.NEAR, 1).cast();
    }
}
