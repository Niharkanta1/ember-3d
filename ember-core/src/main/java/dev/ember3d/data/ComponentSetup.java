package dev.ember3d.data;

import dev.ember3d.core.PublicApi;

/**
 * A game's component registrations (F3-003), in one place: the engine runs it at boot ({@code EngineConfig.components},
 * F3-004) and the build runs it to generate R8 keep rules ({@link KeepRules}) and the component schema
 * ({@link ComponentSchema}), so all of them see the same components. Needs a public no-argument constructor.
 */
@PublicApi
@FunctionalInterface
public interface ComponentSetup {

    void register(ComponentRegistry registry);
}
