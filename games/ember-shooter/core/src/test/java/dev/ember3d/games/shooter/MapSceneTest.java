package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import org.junit.jupiter.api.Test;

/** Starting a map from the editor (F3-058), with the game's real rooms and prefabs. */
class MapSceneTest {

    private final HeadlessRun run = new HeadlessRun(7, null);
    private final World world = new World(false);

    private Level load(String map) {
        return new LevelLoader(HeadlessRun.assets(), run.prefabs).setStrict(true)
                .loadData(world, "map.test", new JsonReader().parse(map));
    }

    @Test
    void thePlayerStartsAtItsSpawnPointOrInTheOrigin() {
        Level level = load("{\"version\": 1, \"objects\": [{\"name\": \"start\", \"spawn\": \"player\","
                + " \"position\": [3, 0, 4]}]}");
        assertThat(MapScene.start(world, level)).isEqualTo(new Vector3(3f, 0f, 4f));
        assertThat(MapScene.start(world, load("{\"version\": 1, \"objects\": []}"))).isEqualTo(new Vector3());
    }

    @Test
    void theFightOfARoomThatIsTheBaseStarts() {
        Level level = load("{\"version\": 1, \"base\": \"room.yard\", \"objects\": []}");
        MapScene.startFights(world, level);
        IntArray all = level.entities();
        int started = 0;
        for (int i = 0; i < all.size; i++) {
            Spawner s = world.get(all.get(i), Spawner.class);
            if (s != null) {
                assertThat(s.started).isTrue();
                started++;
            }
        }
        assertThat(started).isPositive();
    }
}
