package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * What the last {@link AreaChecks#check} found (F3-079): the failure, the objects or gate it concerns and a sentence
 * for messages. Reused; filled by every check.
 */
@PublicApi
public final class CheckReport {

    AreaChecks.Failure failure = AreaChecks.Failure.NONE;
    int object = -1;
    int other = -1;
    int gate = -1;
    String detail = "";

    public AreaChecks.Failure failure() {
        return failure;
    }

    /** The planned object that failed (its index), or -1. */
    public int object() {
        return object;
    }

    /** The second object of an overlap, or -1. */
    public int other() {
        return other;
    }

    /** The gate not reached, or -1. */
    public int gate() {
        return gate;
    }

    /** "object 4 (prefab.crate) overlaps object 7 (prefab.barrel)"; empty when nothing failed. */
    public String detail() {
        return detail;
    }

    void clear() {
        failure = AreaChecks.Failure.NONE;
        object = -1;
        other = -1;
        gate = -1;
        detail = "";
    }

    AreaChecks.Failure fail(AreaChecks.Failure failure, String detail) {
        this.failure = failure;
        this.detail = detail;
        return failure;
    }

    @Override
    public String toString() {
        return failure == AreaChecks.Failure.NONE ? "NONE" : failure + ": " + detail;
    }
}
