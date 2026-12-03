package dev.ember3d.event;

import dev.ember3d.core.PublicApi;

/** Published immediately when the platform suspends the app (window minimised, Android app in the background). */
@PublicApi
public record AppSuspended() {
}
