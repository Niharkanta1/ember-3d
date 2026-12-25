"""demo-shaders (F3-156): writes the assets of the check runLightChecks, which the demo itself does not need.

models/box.gltf, ball.gltf   a white 1 m box and ball with their middle at the origin, as rough as can be
materials/*.material.json    the shaders that must read the same lamps
shaders/matt.*               a shader as a game writes it: white, lit by ember_diffuseLight alone
manifest.json

Usage: python make_lights.py desktop/src/dev/lights
"""
import json
import sys
from pathlib import Path

from make_models import Builder, box_triangles, static_model
from make_surroundings import ball, pbr

MATT = """// White, and lit by the engine's chunk alone: runLightChecks works out in Java what it must look like (F3-156).
#include "ember/lights.glsl"
#include "ember/output.glsl"

void main()
{
	ember_writeColor(ember_diffuseLight(normalize(v_normal)), vec4(1.0, 1.0, 1.0, u_alpha));
}
"""


def round_model():
    b = Builder()
    return b.gltf({"scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": "ball", "mesh": 0}],
                   "meshes": [{"primitives": [dict(ball(b), material=0)]}],
                   "materials": [pbr([0.8, 0.8, 0.8], 0.0, 0.4)]})


def box():
    doc = static_model(box_triangles(1, 1, 1, -0.5), [0.8, 0.8, 0.8])
    doc["materials"][0]["pbrMetallicRoughness"]["roughnessFactor"] = 1.0
    return doc


def write(path, doc):
    path.parent.mkdir(parents=True, exist_ok=True)
    text = doc if isinstance(doc, str) else json.dumps(doc, indent=1) + "\n"
    path.write_text(text, encoding="utf-8", newline="\n")


def main():
    out = Path(sys.argv[1])
    write(out / "models/box.gltf", box())
    write(out / "models/ball.gltf", round_model())
    write(out / "shaders/matt.frag", MATT)
    write(out / "shaders/matt.shader.json", {
        "version": 1, "vertex": "ember/standard.vert", "fragment": "glsl.matt.frag",
        "features": ["lit", "shadowed", "instanced"], "params": {"alpha": {"type": "float", "default": 1.0}},
        "fallback": "ember.unlit"})
    materials = {
        "pbr": {"shader": "ember.pbr"},
        "toon": {"shader": "ember.toon"},
        "ground": {"shader": "ember.ground"},
        "matt": {"shader": "shader.matt"},
        "glass": {"shader": "shader.matt", "params": {"alpha": 0.5}, "blend": "alpha", "depthWrite": False},
    }
    for name, content in materials.items():
        write(out / f"materials/{name}.material.json", dict({"version": 1}, **content))
    entries = [("model.box", "models/box.gltf", "model"), ("model.ball", "models/ball.gltf", "model"),
               ("glsl.matt.frag", "shaders/matt.frag", "glsl"), ("shader.matt", "shaders/matt.shader.json", "shader")]
    entries += [(f"material.{n}", f"materials/{n}.material.json", "material") for n in materials]
    write(out / "manifest.json", {"version": 1, "assets": [
        {"id": i, "path": p, "type": t, "group": "global"} for i, p, t in entries]})


if __name__ == "__main__":
    main()
