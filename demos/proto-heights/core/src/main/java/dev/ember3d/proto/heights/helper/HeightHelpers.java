package dev.ember3d.proto.heights.helper;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import dev.ember3d.proto.heights.component.LedgeEdge;
import dev.ember3d.render.GroundShadow;
import dev.ember3d.render.Model;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Which helpers are on, and what switching them changes in the world. All are on at the start. */
public final class HeightHelpers {

    private static final float SHADOW_STRENGTH = 0.55f;

    private final World world;
    private final Set<HeightHelper> on = EnumSet.allOf(HeightHelper.class);

    public HeightHelpers(World world) {
        this.world = Objects.requireNonNull(world, "world");
    }

    public boolean isOn(HeightHelper helper) {
        return on.contains(helper);
    }

    /** Switches a helper on or off. */
    public void toggle(HeightHelper helper) {
        if (!on.remove(helper)) {
            on.add(helper);
        }
    }

    /** Brings the shadow of {@code player} and the ledge edges in line with the switches; call after a change. */
    public void apply(int player) {
        GroundShadow shadow = player == World.NONE ? null : world.get(player, GroundShadow.class);
        if (shadow != null) {
            shadow.strength = isOn(HeightHelper.SHADOW) ? SHADOW_STRENGTH : 0f;
        }
        IntArray edges = world.family(LedgeEdge.class, Model.class).entities();
        for (int i = 0; i < edges.size; i++) {
            world.get(edges.get(i), Model.class).visible = isOn(HeightHelper.EDGES);
        }
    }
}
