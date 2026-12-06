// Ember3D built-in shader ember.pbr, fragment stage (F3-011): glTF metal-rough PBR, as gdx-gltf draws it.
#include "ember/pbr.glsl"

void main()
{
	vec4 baseColor = getBaseColor();
	ember_writeColor(ember_pbrColor(baseColor), baseColor);
}
