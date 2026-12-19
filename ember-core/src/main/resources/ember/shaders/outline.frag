// Ember3D internal shader ember.outline, fragment stage (F3-015): the outline colour, gamma-corrected, with fog.
// Includes only the fog chunk: the material chunks declare inputs (v_normal, v_texCoord0, ...) that the outline's
// vertex stage does not write, which GLSL ES refuses to link.
#include "ember/fog.glsl"
#include "ember/see_through.glsl"

void main()
{
	seeThroughAlpha();   // opens with the model (F3-081)
	vec3 color = u_outlineColor.rgb;
#ifdef GAMMA_CORRECTION
	color = pow(color, vec3(1.0 / GAMMA_CORRECTION));
#endif
	out_FragColor = vec4(ember_applyFog(color), 1.0);
}
