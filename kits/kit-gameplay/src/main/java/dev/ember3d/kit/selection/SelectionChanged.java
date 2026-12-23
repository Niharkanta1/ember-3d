package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;

/** The player chose others (F3-145). Not sent when some of them die. */
@PublicApi
public record SelectionChanged(Selection selection) {
}
