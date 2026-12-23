package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/** Something to do, on the {@link JobBoard} (F3-149). */
@PublicApi
public final class Job {

    /** The kinds of work that the board knows by itself; recipes add theirs. */
    public static final String CARRY = "carry";
    public static final String BUILD = "build";
    public static final String GATHER = "gather";

    enum Role { MAKE, BRING, FETCH, HEAP, SITE, NODE, POSTED }

    final String kind;
    final Role role;
    final EntityRef place;
    final int number;
    float urgency;
    /** What is carried, and how much is spoken for. */
    String good = "";
    int amount;
    float seconds;
    EntityRef taker;
    float rest;
    boolean over;

    Job(String kind, Role role, EntityRef place, int number, float urgency) {
        this.kind = kind;
        this.role = role;
        this.place = place;
        this.number = number;
        this.urgency = urgency;
    }

    public String kind() {
        return kind;
    }

    /** Where it is. */
    public EntityRef place() {
        return place;
    }

    /** Who does it; null while it is free. */
    public EntityRef taker() {
        return taker;
    }

    /** What {@link JobBoard#post} returned. */
    public int number() {
        return number;
    }
}
