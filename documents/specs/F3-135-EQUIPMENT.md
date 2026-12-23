# F3-135 — Things in the hand, and equipment

- Status: Draft 2026-12-23, at template depth, for the developer's review ("Write 7c specs")
- Phase: 7c
- Module / package: `ember.animation` (`BoneAttachment`), `kit.equipment` (new)
- Depends on: F3-045 (stats), F3-046 (inventory), F3-026 (animation), F3-089 (pose override)
- Tasks: I3-1380

## Goal
A sword put on is in the hand, moves with the arm, and makes its owner stronger. Taken off, all of that is undone.

## Scope
- **`BoneAttachment`** (component, engine): the entity follows a bone of another entity's model, with an offset. It is
  drawn in the same frame as the pose, so nothing trails behind a quick arm. For swords, hats, a lantern with its light,
  an effect at a hand.
- **`EquipmentCatalog`** (`equipment.json`): for an item of the inventory, its slot, its changes to stats, the prefab
  that is shown, its bone and offset.
- **`Equipment`** (component): which item is in which slot. Slots are names that the game chooses, in its data.
- **`EquipmentSystem`:** puts on and takes off. An item that is worn leaves the bag, and what it replaces goes back
  there. Stats get `Modifier`s with the source `equip:<slot>`, which taking off removes. Shows and removes the models.
- **`compare(entity, item)`:** what each stat would become, for the arrows in a shop or bag.

## Non-goals
Clothes that bend with the body (skinned armour), durability, sockets and random properties, item sets, two-handed
rules beyond "this slot also empties that one", the screen (the demo has one to copy), moving `demo-fps` to
`BoneAttachment`.

## Data model
```json
{ "version": 1, "slots": ["hand", "off-hand", "head", "body"], "items": [
  { "item": "sword", "slot": "hand", "stats": [ { "attribute": "damage", "add": 6 } ],
    "prefab": "prefab.held-sword", "bone": "handslot.r" },
  { "item": "axe", "slot": "hand", "also": ["off-hand"], "stats": [ { "attribute": "damage", "add": 11 },
    { "attribute": "speed", "multiply": -0.1 } ], "prefab": "prefab.held-axe", "bone": "handslot.r" } ] }
```

## API sketch
```java
@PublicApi public final class BoneAttachment {                     // ember.animation
    public EntityRef to;  public String bone = "";
    public final Vector3 offset = new Vector3();  public final Vector3 turn = new Vector3();   // metres, degrees
}
@PublicApi public final class Equipment { public String item(String slot); }
@PublicApi public final class EquipmentSystem extends EntitySystem {
    public EquipmentSystem(World world, EquipmentCatalog gear, ItemCatalog items, PrefabLibrary prefabs,
            EventBus events);
    public boolean equip(int entity, String item);                 // false: not carried, or no room for the old one
    public boolean unequip(int entity, String slot);
    public float compare(int entity, String item, String attribute);
}
@PublicApi public record EquipmentChanged(int entity, String slot, String item) {}
```

## API review
- **Happy path:** `gear.equip(player, "sword")`, and nothing else to call.
- **Names:** "equipment" and "slot" are the genre's words, in a kit package. The engine's part has none.
- **Per-frame:** following bones, no garbage. **Order:** it needs the owner's pose of this frame, so the renderer
  places attached models after the models they hang on; a chain (hand, sword, flame) works, a ring is an error.
- **Misuse:** an unknown bone: one error with the model's bones, and the thing stays at the owner's feet. An unknown
  item or slot in the file: refused at loading with file and entry.

## Lifecycle
Attached entities die with their owner and follow it into a ragdoll. `Equipment` saves items only: stats and models are
made anew when loading, so a changed `equipment.json` counts for old saves.

## Acceptance criteria
1. A sword is within 1 mm of its bone in each frame of a running, turning and falling character, also in the shadow.
2. After 1,000 random changes of equipment the stats are what they were, and no item is lost or doubled.
3. With a full bag nothing changes, and `equip` returns false.
4. Saved and loaded, model, slot and stats are the same.
5. Fifty attached things: at most 0.2 ms a frame on the phone.

## Tests
`BoneAttachmentTest` (1), `EquipmentTest` (2 to 4), a picture by the demo, the phone (5).

## Risks
The renderer poses and places models in one pass. If the order inside it turns out to be costly, attached models are
placed in a second, short pass over them only.
