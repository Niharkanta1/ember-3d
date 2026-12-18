// Spike S3-11 trees (throwaway): ember.toon plus a see-through window around the player. The window is a mask
// picture (u_windowMask: white open, black closed) laid over a circle u_windowRadius wide at u_focus (the player's
// chest), seen from the camera: the cone from the camera to the circle. Where a tree lies inside that cone, nearer
// than the player, the mask says how open it is there, and u_windowStyle how that shows:
//   0 smooth: the tree turns see-through by the mask's value (needs the material's alpha blending);
//   1 dithered: a fixed screen pattern cuts more pixels the more open the mask, so it looks half see-through;
//   2 cut: the tree is cut where the mask is above one half, a hard edge in the mask's shape.
#include "ember/toon.glsl"

// How open the window is at this fragment, 0 to 1.
float ember_windowOpen()
{
	vec3 eye = u_cameraPosition.xyz;
	vec3 ray = u_focus - eye;
	float t = dot(v_position - eye, ray) / dot(ray, ray);
	if (t <= 0.0 || t >= 0.97) {
		return 0.0;
	}
	vec3 dir = normalize(ray);
	vec3 right = normalize(cross(dir, vec3(0.0, 1.0, 0.0)));
	vec3 up = cross(right, dir);
	vec3 off = v_position - (eye + ray * t);
	vec2 uv = vec2(dot(off, right), dot(off, up)) / (u_windowRadius * t) * 0.5 + 0.5;
	if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) {
		return 0.0;
	}
	return texture2D(u_windowMask, uv).r;
}

void main()
{
	float open = ember_windowOpen();
	if (u_windowStyle > 1.5) {
		if (open > 0.5) {
			discard;
		}
	} else if (u_windowStyle > 0.5) {
		float pattern = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
		if (open > pattern) {
			discard;
		}
	} else if (open > 0.98) {
		discard;
	}
	vec4 baseColor = getBaseColor();
	vec3 color = ember_pbrColor(baseColor);
#ifndef unlitFlag
	vec3 n = getNormal();
	vec3 v = normalize(u_cameraPosition.xyz - v_position);
	color += ember_rim(n, v, u_rimColor.rgb, u_rimWidth, u_rimStrength);
#endif
	float alpha = u_windowStyle < 0.5 ? 1.0 - open : 1.0;
	ember_writeColor(color, vec4(baseColor.rgb, baseColor.a * alpha));
}
