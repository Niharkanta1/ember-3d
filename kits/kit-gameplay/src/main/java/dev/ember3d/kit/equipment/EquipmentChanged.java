package dev.ember3d.kit.equipment;

import dev.ember3d.core.PublicApi;

/** Another item is in a slot (F3-135); an empty text: the slot is empty now. */
@PublicApi
public record EquipmentChanged(int entity, String slot, String item) {
}
