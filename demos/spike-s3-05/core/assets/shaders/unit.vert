#include "ember/transform.glsl"
#include "ember/shadows.glsl"
#include "glsl.pose"

varying vec3 v_position;
#ifdef normalFlag
varying vec3 v_normal;
#endif
#if defined(colorFlag)
varying vec4 v_color;
attribute vec4 a_color;
#endif
attribute vec2 a_texCoord0;
varying vec2 v_uv;
#ifdef instancedFlag
attribute vec4 a_i_place;
attribute vec4 a_i_look;
attribute vec4 a_i_root;
#endif

void main()
{
#if defined(instancedFlag) && defined(colorFlag)
	vec3 place = vec3(a_i_place.x * 0.01, a_i_place.z * 0.001, a_i_place.y * 0.01);
	float turn = a_i_look.y * (6.2831853 / 256.0);
	mat3x4 m = ember_pose(a_color, int(a_i_place.w), a_i_root.x);
	vec3 local = vec4(a_position, 1.0) * m;
	vec3 n = vec4(a_normal, 0.0) * m;
	v_color = a_i_look.z < 0.5 ? vec4(1.0, 0.45, 0.4, 1.0) : vec4(0.45, 0.6, 1.0, 1.0);
#else
	vec3 place = vec3(0.0);
	float turn = 0.0;
	vec3 local = a_position;
	vec3 n = vec3(0.0, 1.0, 0.0);
#endif
	float c = cos(turn);
	float s = sin(turn);
	local = vec3(c * local.x + s * local.z, local.y, -s * local.x + c * local.z);
	vec4 pos = u_worldTrans * vec4(place + local, 1.0);
	v_position = pos.xyz;
	gl_Position = u_projViewTrans * pos;
	ember_shadowVertex(pos);
	v_uv = a_texCoord0;
#ifdef normalFlag
	v_normal = normalize(vec3(c * n.x + s * n.z, n.y, -s * n.x + c * n.z));
#endif
}
