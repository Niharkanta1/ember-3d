// Ember3D built-in post effect "ember.motion" (F3-158): blurs along the way each place has moved in the picture because
// the camera did. u_strength is how much of a sixtieth of a second the picture is open; it looks the same at any frame
// rate. What is right before the camera (the near layer, the front tenth of the depths) stays sharp.
#include "ember/post.glsl"

uniform mat4 u_emberBack;        // from this picture to the last one, both from -1 to 1
uniform float u_emberShutter;    // sixtieths of a second in a frame, turned round; 0 after a cut
varying vec2 v_uv;

const float EMBER_NEAR_LAYER = 0.1;
const int EMBER_POINTS = 12;

void main()
{
	vec3 color = textureLod(u_source, v_uv, 0.0).rgb;
	out_FragColor = vec4(color, 1.0);
	float depth = textureLod(u_depth, v_uv, 0.0).r;
	if (u_emberShutter <= 0.0 || depth <= EMBER_NEAR_LAYER) {
		return;
	}
	vec4 was = u_emberBack * vec4(vec3(v_uv, depth) * 2.0 - 1.0, 1.0);
	if (was.w <= 0.0) {
		return;
	}
	vec2 way = (v_uv - (was.xy / was.w * 0.5 + 0.5)) * u_strength * u_emberShutter;
	float pixels = length(way / u_texelSize);
	if (pixels < 0.5) {
		return;
	}
	way *= min(1.0, 0.05 / u_texelSize.y / pixels);      // a twentieth of the picture's height at most
	float start = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
	vec4 sum = vec4(color, 1.0);
	for (int i = 0; i < EMBER_POINTS; i++) {
		vec2 uv = v_uv + way * ((float(i) + start) / float(EMBER_POINTS) - 0.5);
		if (textureLod(u_depth, uv, 0.0).r > EMBER_NEAR_LAYER) {
			sum += vec4(textureLod(u_source, uv, 0.0).rgb, 1.0);
		}
	}
	out_FragColor.rgb = sum.rgb / sum.a;
}
