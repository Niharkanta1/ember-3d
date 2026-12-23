package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.kit.common.Hitbox;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.TriggerZone;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Prefabs create the combat kit's and the new common components (F3-029, criterion 9). */
class CombatKitTest extends CombatTestBase {

    @Test
    void prefabsCreateWeaponsHitShapesAndZones() {
        assets.files.put("turret", new JsonReader().parse("""
                { "version": 1, "components": {
                    "Transform": {},
                    "Weapon": { "projectile": "bullet", "rate": 2, "count": 12, "arc": 360, "spin": 15,
                                "impactDecal": "scorch" },
                    "Ammo": { "magazine": 8, "singly": true },
                    "HitParts": { "names": ["head"], "from": [1.4], "to": [1.9], "factors": [2.5] },
                    "Hitbox": { "damage": 2, "knockback": 1 },
                    "Hurtbox": {},
                    "TriggerZone": { "tag": "player", "once": true } } }
                """));
        int e = prefabs.spawn(world, "turret", 0f, 0f, 0f, Map.of());
        Weapon w = weapon(e);
        assertThat(w.projectile).isEqualTo("bullet");
        assertThat(w.rate).isEqualTo(2f);
        assertThat(w.count).isEqualTo(12);
        assertThat(w.arc).isEqualTo(360f);
        assertThat(w.spin).isEqualTo(15f);
        assertThat(w.speed).isEqualTo(18f);
        assertThat(world.get(e, Hitbox.class).damage).isEqualTo(2);
        assertThat(world.get(e, Ammo.class).magazine).isEqualTo(8);
        HitParts parts = world.get(e, HitParts.class);
        assertThat(parts.factors[parts.at(1.5f)]).isEqualTo(2.5f);
        assertThat(parts.at(1f)).isEqualTo(-1);
        assertThat(world.has(e, Hurtbox.class)).isTrue();
        assertThat(world.get(e, TriggerZone.class).once).isTrue();
    }
}
