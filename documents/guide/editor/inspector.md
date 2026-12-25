# The Object panel

Every value of what is selected. **N** over the scene hides and shows it.

## One object
1. Click an object. The panel shows its name, asset, parent, position, rotation and scale, then its components.
2. Drag a number sideways, or Ctrl + click it (or double click) to type one.
3. Rest the mouse on a field to read what it does and in which unit.

- **Grey** fields have the value of the prefab, or the standard. Right click a changed one to take it back.
- **Dragging stops** at what makes sense, such as 0 for a range. Typing can go beyond.
- **`...`** beside an asset opens a list with pictures. An asset can also be dragged there from the
  [asset browser](assets.md).
- **Code** and **Uses** below a component's name lead to [its Java code](code.md).

## Several objects at once
Select them, with Shift + click or a box (B). A change goes to all of them and is one undo step.

![26 objects selected; -- is where they differ](img/inspector-several.png)

- Only the components that all of them have are listed.
- **`--`** stands where they differ. Change it, and all have the same value.
- Position, rotation and scale change one axis at a time: with a new Y all have the same height, and X and Z stay.
- Name, parent and the game's own properties are there for one object only.

**Example:** 50 crates that take more to break: select them, open `Health`, set `max` to 30.

## Help for your own components
Write it at the field. The editor shows it, and so does the Blender add-on:
```java
@FieldHelp(value = "how far it sees", unit = "m", min = 0f, max = 50f)
public float sight = 12f;
```
`min` and `max` limit only dragging in the editor, not the game.
