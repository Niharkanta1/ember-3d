// Ember3D internal post step (F3-153): the brightness of the picture in 32 x 32 fields, as a logarithm.

#include "ember/exposure.glsl"
#include "ember/post.glsl"

varying vec2 v_uv;

void main()
{
	float sum = 0.0;
	for (int y = 0; y < 6; y++) {
		for (int x = 0; x < 6; x++) {
			vec2 at = v_uv + ((vec2(float(x), float(y)) + 0.5) / 6.0 - 0.5) / 32.0;
			vec3 light = min(ember_toLight(texture(u_source, at).rgb), vec3(1000.0));
			sum += log2(max(ember_luminance(light), 0.0001));
		}
	}
	out_FragColor = vec4(sum / 36.0, 0.0, 0.0, 1.0);
}
