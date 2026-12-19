// Ember3D built-in shader ember.pbr, fragment stage (F3-011): glTF metal-rough PBR, as gdx-gltf draws it.
#include "ember/pbr.glsl"
#include "ember/see_through.glsl"

void main()
{
	float window = seeThroughAlpha();
	vec4 baseColor = getBaseColor();
	baseColor.a *= window;
	ember_writeColor(ember_pbrColor(baseColor), baseColor);
}
