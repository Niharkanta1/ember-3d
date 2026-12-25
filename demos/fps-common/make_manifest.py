"""Writes manifest.json of the shooters' assets from the files that are there. Run it with any Python after adding one."""
import json
from pathlib import Path

ASSETS = Path(__file__).parent / "core/assets"
# folder: how its ids begin, and the type
KINDS = {"effects": ("effect", "effect"), "environments": ("env", "environment"), "explosions": ("explosion", "json"),
         "maps": ("map", "json"), "materials": ("material", "material"), "models": ("model", "model"),
         "prefabs": ("prefab", "json"), "ragdolls": ("ragdoll", "json"), "sounds": ("sfx", "sound"),
         "strings": ("strings", "json")}


def row(path):
    folder, stem = path.parts[0], path.name.split(".")[0]
    if path.name in ("manifest.json", "graphics.json") or path.suffix in (".txt", ".ktx"):   # those are found by their names
        return None
    if folder == "textures":
        if path.suffix == ".hdr":
            return "texture." + stem, "texture"
        return "tex." + stem.lower(), "texture"
    if path.suffix == ".navmesh":
        return "nav." + stem, "binary"
    if folder == "nav":
        return "nav." + stem, "json"
    if folder == "animations":
        return ("asm." + stem, "asm") if ".asm." in path.name else ("anim." + stem, "clips")
    if len(path.parts) == 1:
        return "input." + stem.replace("input-", ""), "json"
    return KINDS[folder][0] + "." + stem, KINDS[folder][1]


def main():
    rows = []
    for file in sorted(p for p in ASSETS.rglob("*") if p.is_file()):
        path = file.relative_to(ASSETS)
        found = row(path)
        if found:
            rows.append({"id": found[0], "path": path.as_posix(), "type": found[1], "group": "global"})
    rows.sort(key=lambda r: r["id"])
    ids = [r["id"] for r in rows]
    twice = {i for i in ids if ids.count(i) > 1}
    if twice:
        raise SystemExit("the same id twice: " + ", ".join(sorted(twice)))
    text = ",\n".join("  " + json.dumps(r) for r in rows)
    (ASSETS / "manifest.json").write_text('{ "version": 1, "assets": [\n' + text + "\n] }\n", newline="\n")
    print(len(rows), "assets")


main()
