# Undo, saving and recovery

No change should be lost, and every change can be taken back.

## Undo and redo
| Key | Does |
|---|---|
| **Ctrl + Z** | Takes the last change of the open file back |
| **Ctrl + Y**, **Ctrl + Shift + Z** | Makes it again |

- The *Edit* menu names the change: *Undo Move crate-1*, *Redo Delete 3 objects*.
- A whole drag, or a number while you type it, is one step.
- Each open map and prefab has its own steps, 200 at least. All of them together may take 256 MB; then the oldest go.
- Saving, going to another tab, playing the map and Ctrl + R keep the steps. Closing the file or the editor ends them.
- When you undo back to what was saved, the dot on the tab goes away: there is nothing to save.

## Save
1. **Ctrl + S** saves the file in front, **Ctrl + Shift + S** every file with changes.
2. The bar over the picture says *Saved maps/yard.map.json*, or in red why it could not.

A file is written beside the old one and then takes its place, so it is never half written. If saving fails, the old
file is whole and your changes are still open. A file without changes is not touched.

**In Git** a moved object is one changed line. A prefab or map that was written by hand or by a script gets the
editor's layout with its first change, so that first diff is bigger; its values stay the same.

## When something else changes an open file
For example Git, a text editor, or a second person.

- **You have no unsaved changes:** the editor shows the new content at once. Ctrl + Z still leads back to yours.
- **You have:** it asks.

![The question about a file that was changed on disk](img/saving-outside.png)

| Answer | What happens |
|---|---|
| **Keep mine** | Nothing changes on the screen. Your next save goes over the file |
| **Take theirs** | The file's content is shown. It is one step: Ctrl + Z brings yours back, unsaved |

The cross closes the question; *Changed on disk* then stays in the bar, and **Choose...** asks again. Tabs in the back
are looked at when you go to them.

## After a crash
While you edit, each file with changes is copied every minute, and before the game plays. If the editor crashes or the
power fails, open the same project again:

![The question at the next start, with the file and its time](img/saving-found.png)

1. Look at the names and times.
2. **Restore** opens them, still unsaved. Each has one step, *Changes from before the crash*: Ctrl + Z shows the file
   as it was before.
3. Look at the result and save it. **Remove them** deletes the copies for good.

If you close the window without answering, you are asked again next time.

## Where it is kept
Copies are in `<project>/core/build/editor/recovery`. They go when the file is saved or the project is closed normally.
**`gradlew clean` deletes them,** so restore first. The editor inside a game (F2 without the editor program) keeps no
copies.

## If something does not work
| You see | Reason and remedy |
|---|---|
| "Not saved: ..." | The reason follows: a full disk, or a file that is read-only or open in another program. Remove it and save again |
| "Undo the later changes in ... first" | The change also belongs to another file, which has changed since. Undo there first |
| "... is gone; Save writes it again" | The open file was deleted. Ctrl + S writes what you see |
| "Another editor has this project open" in the log | Only the first of two editors keeps copies. Close one |
| A restored file asks about a change on disk | It was changed after the crash. Choose as above |
