package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The drawn surface of water (F3-082). */
class WaterSurfacesTest {

    private final List<String> calls = new ArrayList<>();
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> {
                if (args.length == 2 && args[1] instanceof MeshData mesh) {
                    mesh.check("surface");
                }
                calls.add(method.getName());
                return null;
            });
    private final World world = new World(false);
    private final TimeState time = new TimeState(1f / 60f);

    private List<Integer> drawn() {
        List<Integer> found = new ArrayList<>();
        var members = world.family(Model.class, Transform.class).entities();
        for (int i = 0; i < members.size; i++) {
            found.add(members.get(i));
        }
        return found;
    }

    @Test
    void everyWaterHasOneSurfaceAtItsLevelThatFollowsAndGoes() {
        WaterSurfaces surfaces = new WaterSurfaces(world, assets, "material.water");
        world.addSystem(surfaces);
        int a = world.create();
        world.add(a, new Transform()).teleport(3f, 1f, 2f);
        world.add(a, new Water()).halfExtents.set(5f, 2f, 7f);
        int b = world.create();
        world.add(b, new Transform());
        world.add(b, new Water());
        for (int i = 0; i < 3; i++) {
            world.runPhase(Phase.UPDATE, time);
        }
        assertThat(calls).containsExactly("createModel");
        assertThat(drawn()).hasSize(2);
        int surface = drawn().get(0);
        Transform t = world.get(surface, Transform.class);
        assertThat(t.position).isEqualTo(new Vector3(3f, 3f, 2f));
        assertThat(t.scale).isEqualTo(new Vector3(5f, 1f, 7f));
        assertThat(world.get(surface, Model.class).material).isEqualTo("material.water");
        world.get(a, Water.class).halfExtents.y = 1f;
        world.runPhase(Phase.UPDATE, time);
        assertThat(t.position.y).isEqualTo(2f);
        world.destroy(a);
        world.remove(b, Water.class);
        world.runPhase(Phase.UPDATE, time);
        world.runPhase(Phase.UPDATE, time);
        assertThat(drawn()).isEmpty();
        world.clear();
        assertThat(calls).containsExactly("createModel", "unload");
    }
}
