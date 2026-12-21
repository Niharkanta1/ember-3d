package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Searches spread over frames (F3-096, criterion 5). */
class NavPathRequestsTest {

    private final NavMesh mesh = NavMeshBuilderTest.build(TestLevel.build(), 16f);
    private final NavQuery query = new NavQuery(mesh);
    private final NavFilter filter = new NavFilter();
    private final List<Integer> finished = new ArrayList<>();
    private final NavPathRequester note = (id, path, found) -> finished.add(id);
    private final Vector3 road = new Vector3(8f, 0f, 17f);
    private final Vector3 bridge = new Vector3(8f, 4f, 17f);

    private static String text(NavMeshPath path) {
        StringBuilder out = new StringBuilder().append(path.partial());
        for (int i = 0; i < path.size(); i++) {
            out.append(' ').append(path.corner(i, new Vector3())).append(path.kind(i)).append(path.linkUserId(i));
        }
        return out.toString();
    }

    @Test
    void slicedSearchesGiveTheSamePaths() {
        NavPathRequests requests = new NavPathRequests(query, 60, 64);
        RandomXS128 random = new RandomXS128(3);
        NavMeshPath path = new NavMeshPath();
        Map<Integer, String> expected = new HashMap<>();
        Map<Integer, String> got = new HashMap<>();
        NavPoint a = new NavPoint();
        NavPoint b = new NavPoint();
        for (int i = 0; i < 60; i++) {
            query.randomPoint(filter, random, a);
            query.randomPoint(filter, random, b);
            assertThat(query.findPath(a.position, b.position, filter, path)).isTrue();
            int id = requests.request(a.position, b.position, filter,
                    (request, lent, found) -> got.put(request, text(lent)));
            expected.put(id, text(path));
        }
        int updates = 0;
        while (requests.pending() > 0) {
            requests.update(7, 10);
            query.findPath(road, bridge, filter, path);   // other searches in between do not disturb it
            updates++;
        }
        assertThat(updates).as("spread over many frames").isGreaterThan(60);
        assertThat(got).isEqualTo(expected);
    }

    @Test
    void aQueueThatIsFullRefuses() {
        NavPathRequests requests = new NavPathRequests(query, 2, 64);
        int first = requests.request(road, bridge, filter, note);
        int second = requests.request(road, bridge, filter, note);
        assertThat(requests.request(road, bridge, filter, note)).isEqualTo(-1);
        requests.update(100_000, 1);
        assertThat(finished).as("one a frame").containsExactly(first);
        assertThat(requests.request(road, bridge, filter, note)).isNotEqualTo(-1);
        requests.update(100_000, 9);
        assertThat(finished).hasSize(3).startsWith(first, second);
        assertThat(requests.pending()).isZero();
        requests.update(100_000, 9);
        assertThat(finished).hasSize(3);
    }

    @Test
    void cancelledRequestsAreNotAnswered() {
        NavPathRequests requests = new NavPathRequests(query, 4, 64);
        int[] ids = new int[4];
        for (int round = 0; round < 3; round++) {   // the ring starts elsewhere each time
            finished.clear();
            for (int i = 0; i < 4; i++) {
                ids[i] = requests.request(road, bridge, filter, note);
            }
            requests.update(2, 9);   // the first is under way
            requests.cancel(ids[0]);
            requests.cancel(ids[2]);
            requests.cancel(12345);
            assertThat(requests.pending()).isEqualTo(2);
            requests.update(100_000, 1);
            assertThat(finished).containsExactly(ids[1]);
            requests.update(100_000, 9);
            assertThat(finished).containsExactly(ids[1], ids[3]);
        }
    }

    @Test
    void aRequesterMayAskAgain() {
        NavPathRequests requests = new NavPathRequests(query, 1, 64);
        NavMeshPath kept = new NavMeshPath();
        requests.request(road, bridge, filter, (id, path, found) -> {
            assertThat(found).isTrue();
            kept.set(path);
            assertThat(requests.request(bridge, road, filter, note)).isPositive();
            assertThatThrownBy(() -> requests.update(1, 1)).isInstanceOf(IllegalStateException.class);
        });
        requests.update(100_000, 5);
        assertThat(finished).hasSize(1);
        NavMeshPath path = new NavMeshPath();
        query.findPath(road, bridge, filter, path);
        assertThat(text(kept)).isEqualTo(text(path));
        assertThatThrownBy(() -> new NavMeshPath(2).set(kept)).hasMessageContaining("does not fit");
    }

    @Test
    void whatCannotBeFoundIsAnswered() {
        NavPathRequests requests = new NavPathRequests(query, 4, 64);
        List<Boolean> found = new ArrayList<>();
        requests.request(road, new Vector3(500f, 0f, 0f), filter, (id, path, f) -> found.add(f || path.size() > 0));
        requests.update(100, 5);
        assertThat(found).containsExactly(false);

        requests.request(road, bridge, filter, (id, path, f) -> found.add(f || path.size() > 0));
        requests.update(4, 5);
        assertThat(found).as("under way").hasSize(1);
        mesh.removeTile(0, 0);
        mesh.removeTile(0, 1);
        requests.update(100_000, 5);
        assertThat(found).as("its tiles went").containsExactly(false, false);
    }
}
