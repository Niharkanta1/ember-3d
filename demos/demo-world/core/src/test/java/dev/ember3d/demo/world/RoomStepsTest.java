package dev.ember3d.demo.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.LevelRoomBuilder;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.StagedRoomBuilder;
import dev.ember3d.scene3d.LevelLoader;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Rooms built in steps (F3-176) are the rooms built at once, with the demo's real modules. */
class RoomStepsTest {

    private final HeadlessWorld game = new HeadlessWorld(7, null);
    private final LevelRoomBuilder builder =
            new LevelRoomBuilder(new LevelLoader(HeadlessWorld.assets(), game.prefabs), game.prefabs,
                    HeadlessWorld.rules());
    private final World world = new World(false);
    private final Matrix4 placement = new Matrix4().translate(24f, 0f, -36f).rotate(Vector3.Y, 90f);

    /** A save names a room's removed props by their place in this list, so the order matters. */
    @Test
    void aRoomInStepsHasTheSameEntitiesInTheSameOrder() {
        Set<String> seen = new HashSet<>();
        for (int sx = 0; sx < 4; sx++) {
            SectorLayout layout = game.generator.generate(7, sx, 0);
            for (int r = 0; r < layout.roomCount(); r++) {
                SectorLayout.Room room = layout.room(r);
                if (!seen.add(room.module().asset())) {
                    continue;
                }
                IntArray whole = new IntArray();
                builder.buildRoom(world, layout, room, placement, whole);
                IntArray steps = IntArray.with(99);   // what was there stays
                StagedRoomBuilder.RoomJob job = builder.start(world, layout, room, placement);
                while (!job.step(steps)) {
                    // the next step
                }
                assertThat(steps.removeIndex(0)).isEqualTo(99);
                assertThat(steps.size).as(room.module().asset()).isEqualTo(whole.size);
                for (int i = 0; i < whole.size; i++) {
                    String name = room.module().asset() + ", " + world.name(whole.get(i));
                    assertThat(world.name(steps.get(i))).as(name).isEqualTo(world.name(whole.get(i)));
                    Vector3 a = world.transforms().getWorldPosition(whole.get(i), new Vector3());
                    Vector3 b = world.transforms().getWorldPosition(steps.get(i), new Vector3());
                    assertThat(a.dst(b)).as(name).isCloseTo(0f, within(1e-4f));
                    assertThat(world.has(steps.get(i), Transform.class)).as(name).isTrue();
                }
            }
        }
        assertThat(seen).as("every module of the rules").hasSize(HeadlessWorld.rules().modules().size());
    }

    /** Leaving while rooms are being built leaves nothing of them behind. */
    @Test
    void aRoomGivenUpWhileItIsBuiltLeavesNothing() {
        game.streamer.unloadAll();
        int before = game.world.entityCount();
        for (int i = 0; i < 40; i++) {
            Vector3 at = game.world.get(game.player, Transform.class).position;
            for (int f = 0; f <= i % 4; f++) {
                game.streamer.update(at.x, at.z);
            }
            game.streamer.unloadAll();
            assertThat(game.world.entityCount()).as("round " + i).isEqualTo(before);
        }
    }
}
