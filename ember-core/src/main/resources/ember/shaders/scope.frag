// Ember3D built-in shader ember.scope, fragment stage (F3-163): the rear glass of a scope, whose texture coordinates go
// from 0 to 1 over it. It shows the picture of a RenderView with a cross in its middle. "on" goes from 0, dark glass, to
// 1, the picture; "eye" is how far beside its axis the eye is, which moves a dark rim over the picture.
#include "ember/material.glsl"
#include "ember/env.glsl"

void main()
{
	vec2 p = (v_texCoord0 - 0.5) * 2.0;
	vec3 picture = texture(u_picture, v_texCoord0).rgb;
	float away = length(p);
	float thick = u_line;
	vec2 side = abs(p);
	float cross = max(step(side.x, thick) * step(u_gap, side.y), step(side.y, thick) * step(u_gap, side.x));
	float bar = max(step(side.x, thick * 4.0) * step(0.45, side.y), step(side.y, thick * 4.0) * step(0.45, side.x));
	float dot = 1.0 - smoothstep(thick * 1.2, thick * 2.0, away);
	picture = mix(picture, u_color.rgb, clamp(max(max(cross, bar), dot), 0.0, 1.0) * u_color.a);
	float rim = 1.0 - smoothstep(0.86, 0.97, length(p + u_eye));
	rim *= 1.0 - smoothstep(0.93, 1.0, away);
	out_FragColor = vec4(mix(u_dark.rgb, picture, u_on * rim), 1.0);   // a finished picture: no light, no gamma correction
}
