// Ember3D "ember/resolve.frag" (F3-158): one colour from the samples of each pixel, before the tone mapping. Each counts
// the less the brighter it is, so that a thin thing before a bright sky has a smooth edge. Desktop only.
#include "ember/exposure.glsl"

uniform sampler2DMS u_emberMulti;
uniform int u_emberMultiCount;

void main()
{
	ivec2 at = ivec2(gl_FragCoord.xy);
	float exposure = ember_exposure();
	vec4 sum = vec4(0.0);
	for (int i = 0; i < u_emberMultiCount; i++) {
		vec3 c = max(texelFetch(u_emberMulti, at, i).rgb, vec3(0.0));
		vec3 light = ember_toLight(c) * exposure;
		sum += vec4(c, 1.0) / (1.0 + max(light.r, max(light.g, light.b)));
	}
	out_FragColor = vec4(sum.rgb / sum.a, 1.0);
}
