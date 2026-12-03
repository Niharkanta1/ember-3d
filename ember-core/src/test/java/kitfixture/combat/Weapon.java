package kitfixture.combat;

import kitfixture.common.Health;

/** Fine: a feature uses kit.common. */
public final class Weapon {
    public int hit(Health health) {
        return --health.current;
    }
}
