package dev.ember3d.physics.internal;

import jolt.RVec3;
import jolt.math.Vec3;
import jolt.physics.body.BodyID;
import jolt.physics.body.BodyInterface;
import jolt.physics.character.CharacterContactListener;
import jolt.physics.character.CharacterContactSettings;
import jolt.physics.character.CharacterVirtual;
import jolt.physics.collision.shape.SubShapeID;

/**
 * Keeps loose bodies from pushing capsules about (F3-064). By itself the library moves a character out of the way of
 * whatever comes, however light, so nothing thrown at it would ever hit it. Bodies it stands on still carry it,
 * platforms still push it, and it keeps up with what it pushes. There is one for all scenes, as in {@link HitListener}.
 */
final class CapsuleListener extends CharacterContactListener {

    /** Towards the body: one that is further below than this is stood on. */
    private static final float BELOW = -0.5f;

    private static CapsuleListener library;

    /** By body index: whether it is dynamic; of the scene whose capsule moves now. */
    private boolean[] loose;
    private BodyInterface bodies;

    private CapsuleListener() {
        set_OnContactAdded(true);
        set_OnContactPersisted(true);
    }

    /** The library must be loaded. */
    static CapsuleListener library() {
        if (library == null) {
            library = new CapsuleListener();
        }
        return library;
    }

    void begin(boolean[] loose, BodyInterface bodies) {
        this.loose = loose;
        this.bodies = bodies;
    }

    @Override
    protected void OnContactAdded(CharacterVirtual character, BodyID body, SubShapeID part, RVec3 at, Vec3 normal,
            CharacterContactSettings settings) {
        judge(body, normal, settings);
    }

    @Override
    protected void OnContactPersisted(CharacterVirtual character, BodyID body, SubShapeID part, RVec3 at, Vec3 normal,
            CharacterContactSettings settings) {
        judge(body, normal, settings);
    }

    private void judge(BodyID body, Vec3 normal, CharacterContactSettings settings) {
        if (loose == null || !loose[body.GetIndex()] || normal.GetY() <= BELOW) {
            return;
        }
        Vec3 v = bodies.GetLinearVelocity(body);
        if (v.GetX() * normal.GetX() + v.GetY() * normal.GetY() + v.GetZ() * normal.GetZ() < 0f) {   // it comes closer
            settings.set_mCanPushCharacter(false);
        }
    }
}
