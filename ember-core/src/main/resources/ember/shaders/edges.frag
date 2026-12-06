// Ember3D built-in post effect "ember.edges" (F3-014, F3-015): lines at silhouettes and inner corners, from the scene
// depth. A silhouette is a neighbour farther by more than u_depthThreshold (relative to the distance); a crease is a
// large second difference of inverse depth, which is linear across any flat surface on screen. Lines fade out between
// u_fadeStart and u_fadeEnd metres. u_width is in pixels of a 1080-pixel-high screen.

#include "ember/post.glsl"

varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	vec2 px = u_texelSize * max(u_width * u_screenSize.y / 1080.0, 1.0);
	float d0 = ember_sceneDistance(v_uv);
	float dl = ember_sceneDistance(v_uv - vec2(px.x, 0.0));
	float dr = ember_sceneDistance(v_uv + vec2(px.x, 0.0));
	float dd = ember_sceneDistance(v_uv - vec2(0.0, px.y));
	float du = ember_sceneDistance(v_uv + vec2(0.0, px.y));
	float farther = max(max(dl, dr), max(dd, du)) - d0;
	float silhouette = step(u_depthThreshold, farther / d0);
	float r0 = 1.0 / d0;
	float crease = (abs(1.0 / dl + 1.0 / dr - 2.0 * r0) + abs(1.0 / dd + 1.0 / du - 2.0 * r0)) / r0;
	float edge = max(silhouette, step(u_creaseThreshold, crease));
	edge *= 1.0 - smoothstep(u_fadeStart, max(u_fadeEnd, u_fadeStart + 0.001), d0);
	edge *= step(d0, u_cameraNearFar.y * 0.999);   // not on the sky
	out_FragColor = vec4(mix(c, u_color.rgb, edge * u_color.a), 1.0);
}
