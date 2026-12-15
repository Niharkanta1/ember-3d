package dev.ember3d.games.shooter;

import dev.ember3d.kit.procgen.SectorLayout;

/** The Warden died (F3-049; its entity still exists during the event); its room is cleared right after. */
record BossDefeated(int warden, SectorLayout layout, int room) {
}
