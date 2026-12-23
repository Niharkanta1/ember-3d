package dev.ember3d.kit.dialogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.camera.CameraProbe;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the camera of a conversation shows, by numbers (F3-133). */
class TalkCameraTest {

    private static final float DT = 1f / 60f;
    private static final float EYES = 1.55f;

    @BeforeAll
    static void loadNatives() {
        GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> world.runPhase(phase, time), 5);
    final Stories stories = new Stories();
    final Talks talks = new Talks(world, stories.assets, events, null, null, new WorldFlags(events));
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 1920f, 1080f);
    /** Walls as x0, z0, x1, z1, without end up and down. */
    final List<float[]> walls = new ArrayList<>();
    /** Things that are round and as tall: the people themselves. */
    final List<Integer> bodies = new ArrayList<>();
    int player;
    int other;
    TalkCamera view;
    boolean rig = true;
    final Vector3 rigAt = new Vector3(-3f, 3f, 1f);

    /** The game's own camera, as long as it is switched on. */
    private final class Rig extends EntitySystem {
        Rig() {
            super(Phase.LATE, world.family(Talker.class));
        }

        @Override
        protected void process(int entity, float delta) {
            if (rig) {
                camera.position.set(rigAt);
                camera.up.set(0f, 1f, 0f);
                camera.direction.set(0.6f, -0.3f, 0.2f).nor();
                camera.fieldOfView = 60f;
                camera.update();
            }
        }
    }

    private final CameraProbe probe = (from, direction, distance, radius, mask, ignore) -> {
        Vector3 at = new Vector3();
        for (float d = 0f; d < distance; d += 0.02f) {
            at.set(from).mulAdd(direction, d);
            for (float[] w : walls) {
                if (at.x > w[0] - radius && at.x < w[2] + radius && at.z > w[1] - radius && at.z < w[3] + radius) {
                    return d;
                }
            }
            for (int body : bodies) {
                Vector3 p = world.get(body, Transform.class).position;
                if (body != ignore && Vector3.dst2(at.x, 0f, at.z, p.x, 0f, p.z) < (0.35f + radius) * (0.35f + radius)
                        && at.y > p.y && at.y < p.y + 1.8f) {
                    return d;
                }
            }
        }
        return distance;
    };

    /** A story of lines, each "tag|text", as inklecate writes it. */
    private static JsonValue story(String... lines) {
        StringBuilder out = new StringBuilder("{ \"inkVersion\": 21, \"root\": [ [ \"done\", null ], \"done\", "
                + "{ \"talk\": [ ");
        for (String line : lines) {
            String[] parts = line.split("\\|");
            out.append("\"^").append(parts[1]).append("\", ");
            if (!parts[0].isEmpty()) {
                out.append("\"#\", \"^").append(parts[0]).append("\", \"/#\", ");
            }
            out.append("\"\\n\", ");
        }
        return new JsonReader().parse(out + "\"end\", null ] } ], \"listDefs\": {} }");
    }

    private void people(float apart, float up, float eyesOfOther) {
        player = world.create();
        world.add(player, new Transform());
        other = world.create();
        world.add(other, new Transform()).position.set(0f, up, apart);
        Talker talker = world.add(other, new Talker());
        talker.story = "ink.test";
        talker.knot = "talk";
        talker.name = "Tom";
        talker.eyeHeight = eyesOfOther;
        bodies.add(player);
        bodies.add(other);
        view = new TalkCamera(world, talks, camera, time, probe).free(() -> rig = false, () -> rig = true);
        view.inSeconds = 0f;
        view.outSeconds = 0f;
        world.addSystem(talks);
        world.addSystem(new Rig());
        world.addSystem(view);
        frame();
    }

    private void frame() {
        loop.frame();
    }

    private Vector3 head(int entity) {
        Talker talker = world.get(entity, Talker.class);
        return new Vector3(world.get(entity, Transform.class).position)
                .add(0f, talker != null && talker.eyeHeight > 0f ? talker.eyeHeight : EYES, 0f);
    }

    /** The head is in the middle half and nothing is before it. */
    private void assertSeen(int speaker, String shot) {
        Vector3 head = head(speaker);
        Vector3 on = new Vector3(head).prj(camera.combined);
        assertThat(Math.abs(on.x)).as(shot + ": aside").isLessThan(0.5f);
        assertThat(Math.abs(on.y)).as(shot + ": up or down").isLessThan(0.5f);
        assertThat(new Vector3(head).sub(camera.position).dot(camera.direction)).as(shot).isPositive();
        Vector3 way = new Vector3(camera.position).sub(head);
        float length = way.len();
        assertThat(probe.free(head, way.scl(1f / length), length, 0.01f, ~0, speaker))
                .as(shot + ": nothing before the face").isGreaterThan(length - 0.03f);
    }

    /** All shots of both, twice. */
    private void talkThrough() {
        stories.json.put("ink.test", story("|Tom: a", "|player: b", "|Tom: c", "shot:close|Tom: d",
                "shot:close|player: e", "shot:both|Tom: f", "shot:wide|player: g", "shot:shoulder|player: h",
                "|Nobody says this", "shot:none|Tom: i"));
        assertThat(talks.start(player, other)).isTrue();
        Vector3 across = head(other).sub(head(player));
        float side = 0f;
        for (int i = 0; i < 10; i++) {
            frame();
            Talk talk = talks.current();
            assertSeen(talk.speaking() == World.NONE ? other : talk.speaking(), i + " " + view.shot());
            Vector3 at = new Vector3(camera.position).sub(head(player));
            float now = Math.signum(across.x * at.z - across.z * at.x);
            assertThat(now).as("the side of the line").isNotZero();
            assertThat(side == 0f || side == now).as("the same side").isTrue();
            side = now;
            talk.next();
        }
        assertThat(talks.current()).isNull();
        frame();
        frame();
        assertThat(rig).isTrue();
        assertThat(camera.position.dst(rigAt)).isLessThan(0.001f);
    }

    @ParameterizedTest
    @CsvSource({"2, 0, 0", "0.8, 0, 0", "3, 0, 0", "2, 0, 1.1", "2, 0, 2.1", "1.5, 0.75, 0", "1.5, -0.75, 1.2",
            "3, 1.5, 0", "1.5, 0, 0", "1.2, 0, 0"})
    void theSpeakerIsAlwaysInTheMiddle(float apart, float up, float eyes) {
        people(apart, up, eyes);
        talkThrough();
    }

    @Test
    void theShotsAreThoseAsked() {
        people(2f, 0f, 0f);
        stories.json.put("ink.test", story("|Tom: a", "|Tom: b", "shot:close|Tom: c", "shot:Wide|Tom: d",
                "|A narrator", "shot:none|player: e"));
        talks.start(player, other);
        List<TalkShot> seen = new ArrayList<>();
        while (talks.current() != null) {
            frame();
            seen.add(view.shot());
            talks.current().next();
        }
        assertThat(seen).containsExactly(TalkShot.BOTH, TalkShot.SHOULDER, TalkShot.CLOSE, TalkShot.WIDE,
                TalkShot.BOTH, TalkShot.SHOULDER);
    }

    @ParameterizedTest
    @CsvSource({"1, 1, 2", "-1, 1, 2", "1, -1, 2", "-1, -1, 2", "1, 1, 0.8", "-1, -1, 0.8", "1, 1, 3", "-1, 1, 3"})
    void inACornerTheSpeakerIsSeen(float x, float z, float apart) {
        // One wall along the two and one behind the player or the other, both close.
        float beside = x * 0.8f;
        walls.add(new float[] {Math.min(beside, beside + x * 0.2f), -9f, Math.max(beside, beside + x * 0.2f), 9f});
        float behind = z > 0f ? apart + 0.7f : -0.7f;
        walls.add(new float[] {-9f, Math.min(behind, behind + z * 0.2f), 9f, Math.max(behind, behind + z * 0.2f)});
        people(apart, 0f, 0f);
        talkThrough();
    }

    @Test
    void itGlidesThereAndBackToWhereTheGameHasTheCamera() {
        people(2f, 0f, 0f);
        view.inSeconds = 0.5f;
        view.outSeconds = 0.5f;
        stories.json.put("ink.test", story("|Tom: a", "|Tom: b"));
        Vector3 before = new Vector3(camera.direction);
        talks.start(player, other);
        Vector3 last = new Vector3(camera.position);
        for (int i = 0; i < 40; i++) {
            frame();
            assertThat(camera.position.dst(last)).as("no jump").isLessThan(0.4f);
            last.set(camera.position);
        }
        assertThat(camera.fieldOfView).isEqualTo(40f);
        assertThat(rig).isFalse();
        frame();
        assertThat(camera.position.dst(last)).as("it stands").isLessThan(1e-4f);
        talks.current().end();   // in the middle
        for (int i = 0; i < 40; i++) {
            frame();
            assertThat(camera.position.dst(last)).isLessThan(0.4f);
            last.set(camera.position);
        }
        assertThat(rig).isTrue();
        assertThat(camera.position.dst(rigAt)).isLessThan(0.01f);
        assertThat(Math.toDegrees(Math.acos(Math.min(1f, camera.direction.dot(before))))).isLessThan(0.1);
        assertThat(camera.fieldOfView).isEqualTo(60f);
    }

    @Test
    void aCameraThatStandsStillIsPutBack() {
        people(2f, 0f, 0f);
        rig = false;   // nobody moves it
        view.free(() -> { }, () -> { });
        Vector3 at = new Vector3(camera.position);
        Vector3 direction = new Vector3(camera.direction);
        view.outSeconds = 0.3f;
        stories.json.put("ink.test", story("|Tom: a", "|Tom: b"));
        talks.start(player, other);
        frame();
        assertThat(camera.position.dst(at)).isGreaterThan(1f);
        world.destroy(other);
        for (int i = 0; i < 30; i++) {
            frame();
        }
        assertThat(camera.position.dst(at)).isLessThan(0.01f);
        assertThat(camera.direction.dst(direction)).isLessThan(0.001f);
        assertThat(camera.fieldOfView).isCloseTo(60f, within(1e-3f));
    }

    @Test
    void aLineCanMoveItsSpeaker() {
        people(2f, 0f, 0f);
        world.add(other, new Animator("Idle"));
        stories.json.put("ink.test", story("anim:Cheer|Tom: a", "anim:Cheer|player: b"));
        talks.start(player, other);
        AnimationLayer layer = world.get(other, AnimationLayer.class);
        assertThat(layer.clip).isEqualTo("Cheer");
        assertThat(layer.playCount()).isEqualTo(1);
        talks.current().next();
        assertThat(world.has(player, AnimationLayer.class)).as("nothing to move").isFalse();
    }
}
