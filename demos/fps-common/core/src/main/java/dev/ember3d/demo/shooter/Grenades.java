package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.audio.Audio;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.physics.Explosion;
import dev.ember3d.physics.RigidBody;

/** Grenades that fly, roll and go off (F3-164), the player's and those that soldiers ask for. */
public final class Grenades {

    private static final float FUSE = 2.4f;
    private static final float GRAVITY = 9.81f;
    private static final float HAND = 1.5f;
    private static final float MOST_SPEED = 17f;

    private static final class Thrown {
        int entity;
        int owner;
        float left;
        float fell;
    }

    private final LevelPlay play;
    private final PrefabLibrary prefabs;
    private final Audio audio;
    private final Array<Thrown> thrown = new Array<>();
    private final Vector3 from = new Vector3();
    private final Vector3 speed = new Vector3();

    /** @param audio may be null */
    public Grenades(LevelPlay play, PrefabLibrary prefabs, Audio audio) {
        this.play = play;
        this.prefabs = prefabs;
        this.audio = audio;
    }

    /** Throws one so that it comes down there, or as near as an arm can. */
    public void throwAt(int owner, Vector3 to) {
        from.set(play.at(owner)).add(0f, HAND, 0f);
        speed.set(to).sub(from);
        float up = speed.y;
        speed.y = 0f;
        float flat = speed.len();
        float seconds = Math.max(0.5f, Math.min(1.3f, flat / 13f));
        speed.scl(1f / seconds);
        speed.y = up / seconds + GRAVITY * seconds / 2f;
        go(owner);
    }

    /** Throws one along the view, a little upwards. */
    public void throwAlong(int owner, Vector3 ahead) {
        from.set(play.at(owner)).add(0f, HAND, 0f);
        speed.set(ahead).nor().scl(14f).add(0f, 3.4f, 0f);
        go(owner);
    }

    private void go(int owner) {
        speed.limit(MOST_SPEED);
        float flat = Math.max(0.01f, (float) Math.sqrt(speed.x * speed.x + speed.z * speed.z));
        from.add(speed.x / flat * 0.45f, 0f, speed.z / flat * 0.45f);
        Thrown t = new Thrown();
        t.entity = prefabs.spawn(play.world, "prefab.grenade", from.x, from.y, from.z);
        t.owner = owner;
        t.left = FUSE;
        RigidBody body = play.world.get(t.entity, RigidBody.class);
        body.startVelocity.set(speed);
        body.startSpin.set(4f, 1f, 6f);
        thrown.add(t);
        sound("sfx.throw", from);
    }

    public int flying() {
        return thrown.size;
    }

    /** Where one lies or flies. */
    public Vector3 at(int index) {
        return play.at(thrown.get(index).entity);
    }

    /** Each frame. */
    public void update(float delta) {
        for (int i = 0; i < play.soldiers.alive(); i++) {
            int e = play.soldiers.get(i);
            CoverUser u = play.world.get(e, CoverUser.class);
            if (u != null && u.wantsThrow) {
                u.wantsThrow = false;
                throwAt(e, u.throwAt);
            }
        }
        for (int i = thrown.size - 1; i >= 0; i--) {
            Thrown t = thrown.get(i);
            float rises = play.physics.getVelocity(t.entity, speed).y;
            if (t.fell < -2f && rises > -0.5f) {
                sound("sfx.bounce", play.at(t.entity));
            }
            t.fell = rises;
            t.left -= delta;
            if (t.left <= 0f) {
                thrown.removeIndex(i);
                Explosion blast = new Explosion().set(play.explosions.defined("explosion.grenade"));
                blast.centre.set(play.world.get(t.entity, Transform.class).position).add(0f, 0.15f, 0f);
                blast.owner = t.owner;
                play.world.destroy(t.entity);
                play.explosions.explode(blast);
            }
        }
    }

    private void sound(String id, Vector3 where) {
        if (audio != null) {
            audio.playAt(id, where.x, where.y, where.z);
        }
    }
}
