package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** Belongs to the {@link Squad} of a number (F3-130). */
@PublicApi
public final class SquadMember {

    public int squad;
    /** Written by {@link SquadSystem}. */
    public SquadRole role = SquadRole.HOLD;

    public SquadMember() {
    }

    public SquadMember(int squad) {
        this.squad = squad;
    }
}
