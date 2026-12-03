package dev.ember3d.save;

import dev.ember3d.core.PublicApi;

/** Upgrades a slot's data by one version, in place (F-013). */
@PublicApi
@FunctionalInterface
public interface SaveMigration {

    void migrate(SaveData data);
}
