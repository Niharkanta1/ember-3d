// White, and lit by the engine's chunk alone: runLightChecks works out in Java what it must look like (F3-156).
#include "ember/lights.glsl"
#include "ember/output.glsl"

void main()
{
	ember_writeColor(ember_diffuseLight(normalize(v_normal)), vec4(1.0, 1.0, 1.0, u_alpha));
}
