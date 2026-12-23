package dev.ember3d.demo.strategy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.Buildings;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.Model;

/** The way through a gate is open, until enemies come near. */
final class Gates extends EntitySystem {

    private static final float NEAR = 7f;
    private static final int EVERY = 15;

    private final Buildings buildings;
    private final Family units;
    private final IntSet open = new IntSet();
    private final IntArray children = new IntArray();
    int step;

    Gates(World world, Buildings buildings) {
        super(Phase.FIXED, world.family(Building.class, Transform.class, Team.class));
        this.buildings = buildings;
        units = world.family(Unit.class, Transform.class, Team.class);
    }

    @Override
    protected void begin() {
        step++;
    }

    @Override
    protected void process(int gate, float delta) {
        if ((step + gate) % EVERY != 0 || !"gate".equals(world().get(gate, Building.class).type)
                || !buildings.finished(gate)) {
            return;
        }
        Transform t = world().get(gate, Transform.class);
        boolean calm = !enemies(gate, t);
        NavGrid grid = buildings.grid();
        int x = grid.cellX(t.position.x);
        int z = grid.cellZ(t.position.z);
        if (calm != grid.isWalkable(x, z)) {
            grid.setWalkable(x, z, calm);
        }
        if (calm != open.contains(gate)) {
            if (calm) {
                open.add(gate);
            } else {
                open.remove(gate);
            }
        }
        children.clear();
        world().transforms().getChildren(gate, children);
        for (int i = 0; i < children.size; i++) {
            Model doors = world().get(children.get(i), Model.class);
            if (doors != null) {
                doors.visible = !calm;
                doors.tint.set(world().get(gate, Model.class).tint);
            }
        }
    }

    private boolean enemies(int gate, Transform t) {
        int team = world().get(gate, Team.class).id;
        IntArray all = units.entities();
        for (int i = 0; i < all.size; i++) {
            Transform o = world().get(all.get(i), Transform.class);
            if (world().get(all.get(i), Team.class).id != team && o.position.dst2(t.position) < NEAR * NEAR) {
                return true;
            }
        }
        return false;
    }
}
