// Spike S3-11 grass (throwaway): the standard vertex stage for baked grass, plus wind. TEXCOORD_0.y is the sway
// weight, 0 at a blade's root and 1 at its tip; the sway's phase follows the world position, so tufts move apart.
// Blades beyond u_fadeFar shrink to nothing, so far grass costs no pixels.
#include "ember/transform.glsl"
#include "ember/shadows.glsl"

attribute vec2 a_texCoord0;
uniform vec4 u_cameraPosition;
varying vec3 v_position;
#ifdef normalFlag
varying vec3 v_normal;
#endif
#if defined(colorFlag)
varying vec4 v_color;
attribute vec4 a_color;
#endif

void main()
{
#if defined(colorFlag)
	v_color = a_color;
#endif
	mat4 skin = mat4(1.0);
	vec4 pos = ember_worldPosition(skin);
	float w = a_texCoord0.y;
	float phase = u_time * u_windSpeed + pos.x * 0.35 + pos.z * 0.21;
	pos.x += w * u_windStrength * (sin(phase) + 0.4 * sin(phase * 2.3 + pos.z));
	pos.z += w * u_windStrength * 0.5 * cos(phase * 1.3);
	float far = distance(pos.xyz, u_cameraPosition.xyz);
	float keep = 1.0 - smoothstep(u_fadeFar * 0.8, u_fadeFar, far);
	pos.y -= w * (1.0 - keep) * 0.8;
	v_position = pos.xyz;
	gl_Position = u_projViewTrans * pos;
	ember_shadowVertex(pos);
#ifdef normalFlag
	v_normal = ember_worldNormal(skin);
#endif
}
