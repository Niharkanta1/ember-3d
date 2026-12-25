# Disk space

Building games leaves many files behind, most of all for Android. The editor shows them and cleans them.

![The panel Disk space](img/disk-space.png)

## Clean now
1. Open *Window > Disk space*. After a moment it shows what each kind takes.
2. Tick what may go. *Built phone apps* is not ticked at first.
3. Press **Clean**. It says how much is free again.

Everything listed can be made again; only the next build takes longer. Your sources, maps, unsaved work and
[exports](export.md) are never among it. While a build is running, the button waits.

## Clean by itself
When you close the editor, it removes what was not used for 3 days. The window is gone at once; the program needs a few seconds
more. Change the days in the panel, or untick the line to switch it off. Phone apps are never removed this way.

## Not cleaned
Gradle keeps the downloaded libraries in `.gradle` in your user folder, for all your projects. The editor leaves them alone.
