package dev.ember3d.nav.internal;

import org.recast4j.detour.crowd.CrowdAgent;
import org.recast4j.detour.crowd.CrowdAgentParams;

/** One agent of a {@link MeshCrowd}. The public fields are what the crowd reports after a step. */
public final class Walker {

    /** What it was told to do. */
    static final int NOTHING = 0;
    static final int GO = 1;
    static final int STEER = 2;
    /** It came to where it was sent, or as near as it could, and stands. */
    static final int THERE = 3;

    /** Where it is, on the mesh. */
    public float x;
    public float y;
    public float z;
    /** The velocity it wants after keeping off the others, metres a second. */
    public float velocityX;
    public float velocityZ;
    /** The place it was sent to cannot be reached; it goes as near as it can. */
    public boolean noWay;

    /** The link it came to: from where to where, its kind and number. */
    public final float[] linkStart = new float[3];
    public final float[] linkEnd = new float[3];
    public int linkKind;
    public int linkUserId;

    final CrowdAgentParams params = new CrowdAgentParams();
    final MeshCrowd crowd;
    /** Null while it is not on the mesh. */
    CrowdAgent agent;
    int order = NOTHING;
    /** Where it was sent, on the mesh, whether it can be reached or not. */
    final float[] goal = new float[3];
    /** 0 while there is no mesh yet; the goal is then the point asked for. */
    long goalPolygon;
    /** The crowd has been given the goal, or the nearest point to it. */
    boolean asked;
    /** It was given the nearest point only. */
    boolean askedNearest;
    /** Its goal must be looked for with a search of our own. */
    boolean lost;
    /** Seconds until it may search again. */
    float searchWait;
    /** Metres its goal has moved since its way was last found anew. */
    float shifted;
    boolean onLink;
    /** It has no way, but the mesh has changed: it is looked for again. */
    boolean again;

    Walker(MeshCrowd crowd) {
        this.crowd = crowd;
    }

    /** Whether it is on the mesh. */
    public boolean placed() {
        return agent != null;
    }

    /** Whether it has come to a link and not been taken off it. */
    public boolean onLink() {
        return onLink;
    }

    /** Whether it was sent somewhere; also while it is on its way, or stands there. */
    public boolean sent() {
        return order == GO || order == THERE;
    }

    public boolean moving() {
        return order == GO || order == STEER;
    }

    public boolean there() {
        return order == THERE;
    }
}
