package dev.ember3d.demo.rpg;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.equipment.Equipment;

/** How the player fights with what they hold. */
final class Arms {

    private Arms() {
    }

    /** Sets up the fighter for what is in the hand; {@code damage} and {@code armour} come from the stats. */
    static void ready(World world, int player, float damage) {
        Fighter f = world.get(player, Fighter.class);
        Equipment worn = world.get(player, Equipment.class);
        String hand = worn.item("hand");
        f.damage = Math.max(1, Math.round(damage));
        f.shoots = "bow".equals(hand);
        f.second = "";
        f.reach = 1f;
        f.width = 0.8f;
        f.rest = 0.12f;
        f.clipSpeed = 1.5f;
        switch (hand) {
            case "bow" -> {
                f.clip = "2H_Ranged_Shoot";
                f.clipSpeed = 1.2f;
                f.rest = 0.35f;
            }
            case "axe" -> {
                f.clip = "2H_Melee_Attack_Slice";
                f.second = "2H_Melee_Attack_Chop";
                f.reach = 1.25f;
                f.width = 1.2f;
                f.rest = 0.25f;
            }
            case "sword" -> {
                f.clip = "1H_Melee_Attack_Slice_Diagonal";
                f.second = "1H_Melee_Attack_Slice_Horizontal";
                f.reach = 1.1f;
                f.width = 1f;
            }
            default -> f.clip = "1H_Melee_Attack_Slice_Diagonal";
        }
    }
}
