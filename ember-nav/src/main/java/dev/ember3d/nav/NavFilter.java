package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.PolyFilter;

/**
 * Where one kind of agent may go and what it likes: areas and links allowed, and what a metre costs in each area. May
 * be changed at any time and shared by any number of agents.
 */
@PublicApi
public final class NavFilter {

    /** Areas allowed, a bit each: {@code 1 << NavAreas.WATER}. All at first. */
    public int includeAreas = ~0;
    /** Areas not allowed, even if included. None at first. */
    public int excludeAreas;
    /** Link kinds allowed, a bit each: {@code 1 << NavLinkKind.JUMP.ordinal()}. All at first. */
    public int includeLinks = ~0;

    private final PolyFilter filter = new PolyFilter();

    /** Allows everything; a metre of water costs 3, of grass 1.2, of anything else 1. */
    public NavFilter() {
        setCost(NavAreas.WATER, 3f);
        setCost(NavAreas.GRASS, 1.2f);
    }

    /**
     * What a metre of an area costs, above 0: 3 means that a way three times as long around it is as good. Costs below
     * 1 make every search look at more of the mesh. Links cost their length.
     */
    public void setCost(int area, float multiplier) {
        NavAreas.check(area);
        if (!(multiplier > 0f) || multiplier == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("A cost is above 0 and finite, not " + multiplier
                    + "; use excludeAreas to forbid an area");
        }
        filter.setCost(area, multiplier);
    }

    public float cost(int area) {
        NavAreas.check(area);
        return filter.cost(area);
    }

    /** For a search, with the public fields as they are now. */
    PolyFilter current() {
        filter.areas = includeAreas & ~excludeAreas;
        filter.links = includeLinks;
        return filter;
    }
}
