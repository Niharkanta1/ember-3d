#include "ember/lights.glsl"
#include "ember/output.glsl"
#include "glsl.waves.glsl"

void main()
{
	vec3 n = normalize(getNormal() + vec3(waves(v_position.xz), 0.0, 0.0));
	vec3 colour = mix(u_shallow.rgb, u_deep.rgb, 0.5 + 0.5 * n.y);
	ember_writeColor(colour * ember_diffuseLight(n), vec4(colour, 0.8));
}
