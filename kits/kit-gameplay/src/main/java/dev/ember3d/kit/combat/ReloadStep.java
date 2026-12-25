package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/** A step of reloading began and takes so many {@code seconds} (F3-163). See {@link ReloadSteps}. */
@PublicApi
public record ReloadStep(int entity, ReloadSteps.Step step, float seconds) {
}
