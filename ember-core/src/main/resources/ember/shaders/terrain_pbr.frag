// Ember3D built-in shader ember.terrain_pbr, fragment stage (F3-113): the layers of a landscape, lit as ember.pbr does by
// every light and the sky.
#include "ember/pbr.glsl"
#include "ember/terrain.glsl"

void main()
{
	vec4 baseColor = vec4(ember_terrainColor(normalize(v_normal).y), 1.0);
	ember_writeColor(ember_pbrColor(baseColor), baseColor);
}
