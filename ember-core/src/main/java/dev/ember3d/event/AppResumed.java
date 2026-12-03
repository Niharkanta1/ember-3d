package dev.ember3d.event;

import dev.ember3d.core.PublicApi;

/** Published immediately when the app runs again after {@link AppSuspended}. */
@PublicApi
public record AppResumed() {
}
