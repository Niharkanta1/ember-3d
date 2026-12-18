package dev.ember3d.proto.heights.combat;

import com.badlogic.gdx.math.Vector3;

/** What the combat systems tell the scene, for sounds and the count on the screen. */
public interface ShotListener {

    /** A shot left the gun. */
    void fired(Vector3 origin);

    /** A shot brought a target down. */
    void hit(int target, Vector3 place);

    /** A shot met something else, or flew too far. */
    void missed(Vector3 place);
}
