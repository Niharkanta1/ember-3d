package dev.ember3d.app;

import dev.ember3d.core.PublicApi;

/** How a {@link SplitScreen} divides the window for two; three and four people have a quarter each. */
@PublicApi
public enum SplitLayout {
    SIDE_BY_SIDE,
    /** One above the other. */
    STACKED
}
