// Ember3D vertex shader "ember/grass.vert" (F3-080): ground cover drawn from the 16-byte records of a ModelInstances
// (see InstanceRecord). Each record places, sizes and turns one tuft; the tuft bends with the environment's wind
// (u_wind: metres per second along X and Z, and the share gusts change), weighted from root to tip by the red channel
// of the tuft's vertex colour (0 at the root, 1 at the tip); beyond u_fadeStart metres from the camera it shrinks into
// the ground, gone at u_fadeEnd. v_color blends the root colour (the ground's, linear, from the record) into the tint
// of the palette (u_tint0 to u_tint7, colours as on the screen) at the tip; ember/toon.frag multiplies the
// material's colour by it. Without instancing (a single Model) the tuft is drawn as it is, in tint 0.
#include "ember/transform.glsl"
#include "ember/shadows.glsl"

uniform vec4 u_cameraPosition;
uniform vec3 u_wind;

varying vec3 v_position;
#ifdef normalFlag
#ifdef tangentFlag
varying mat3 v_TBN;
#else
varying vec3 v_normal;
#endif
#endif

#ifdef textureFlag
attribute vec2 a_texCoord0;
varying vec2 v_texCoord0;
uniform mat3 u_texCoord0Transform;
#endif

#ifdef textureCoord1Flag
attribute vec2 a_texCoord1;
varying vec2 v_texCoord1;
uniform mat3 u_texCoord1Transform;
#endif
#if defined(colorFlag)
varying vec4 v_color;
attribute vec4 a_color;
#endif

#ifdef instancedFlag
attribute vec4 a_i_place;   // x and z in centimetres, y in millimetres, spare
attribute vec4 a_i_look;    // size, turn, tint and sway, 0 to 255 each
attribute vec4 a_i_root;    // root colour, and 1 when it is set
#endif

vec3 ember_grassTint(float index)
{
	if (index < 0.5) return u_tint0.rgb;
	if (index < 1.5) return u_tint1.rgb;
	if (index < 2.5) return u_tint2.rgb;
	if (index < 3.5) return u_tint3.rgb;
	if (index < 4.5) return u_tint4.rgb;
	if (index < 5.5) return u_tint5.rgb;
	if (index < 6.5) return u_tint6.rgb;
	return u_tint7.rgb;
}

void main()
{
#ifdef instancedFlag
	vec3 place = vec3(a_i_place.x * 0.01, a_i_place.z * 0.001, a_i_place.y * 0.01);
	float size = 0.5 + a_i_look.x / 255.0;
	float turn = a_i_look.y * (6.2831853 / 256.0);
	float tintIndex = a_i_look.z;
	float sway = a_i_look.w / 255.0;
	vec4 root = a_i_root;
#else
	vec3 place = vec3(0.0);
	float size = 1.0;
	float turn = 0.0;
	float tintIndex = 0.0;
	float sway = 1.0;
	vec4 root = vec4(0.0);
#endif
#if defined(colorFlag)
	float weight = a_color.r;
#else
	float weight = clamp(a_position.y, 0.0, 1.0);
#endif
	vec4 base = u_worldTrans * vec4(place, 1.0);
	float far = distance(base.xyz, u_cameraPosition.xyz);
	float keep = 1.0 - smoothstep(u_fadeStart, max(u_fadeEnd, u_fadeStart + 0.01), far);
	float c = cos(turn);
	float s = sin(turn);
	vec3 local = a_position * size;
	local = vec3(c * local.x + s * local.z, local.y * keep, -s * local.x + c * local.z);
	vec4 pos = u_worldTrans * vec4(place + local, 1.0);

	vec2 wind = u_wind.xy;
	float speed = length(wind);
	vec2 along = speed > 0.001 ? wind / speed : vec2(1.0, 0.0);
	float phase = u_time * u_gustSpeed + base.x * 0.21 + base.z * 0.17;
	float gust = 1.0 - u_wind.z + u_wind.z * (0.5 + 0.5 * sin(phase) * sin(phase * 0.37 + 1.3));
	float bend = min(u_bendMax, u_bend * speed * gust) * weight * weight * sway * keep;
	float flutter = u_flutter * weight * sway * keep * sin(u_time * 3.1 + base.x * 1.7 + base.z * 1.3);
	pos.xz += along * bend + vec2(-along.y, along.x) * flutter;
	pos.y -= 0.35 * bend * weight;

	v_position = pos.xyz;
	gl_Position = u_projViewTrans * pos;
	ember_shadowVertex(pos);
#if defined(colorFlag)
	vec3 tip = pow(ember_grassTint(tintIndex), vec3(2.2));   // the palette has screen colours, light is linear
	vec3 bottom = root.a > 0.5 ? root.rgb : tip * u_rootShade;
	v_color = vec4(mix(bottom, tip, weight), 1.0);
#endif
#ifdef textureFlag
	v_texCoord0 = (u_texCoord0Transform * vec3(a_texCoord0, 1.0)).xy;
#endif
#ifdef textureCoord1Flag
	v_texCoord1 = (u_texCoord1Transform * vec3(a_texCoord1, 1.0)).xy;
#endif
#ifdef normalFlag
	vec3 n = a_normal;
	n = vec3(c * n.x + s * n.z, n.y, -s * n.x + c * n.z);
	vec3 normalW = normalize(mix(vec3(0.0, 1.0, 0.0), normalize(mat3(u_worldTrans) * n), u_normalShare));
#ifdef tangentFlag
	vec3 t = a_tangent.xyz;
	vec3 tangentW = normalize(mat3(u_worldTrans) * vec3(c * t.x + s * t.z, t.y, -s * t.x + c * t.z));
	v_TBN = mat3(tangentW, cross(normalW, tangentW) * a_tangent.w, normalW);
#else
	v_normal = normalW;
#endif
#endif
}
