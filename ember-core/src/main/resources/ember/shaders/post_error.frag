// Ember3D internal post step (F3-014): drawn in dev runs in place of a post effect whose shader failed. Its input with
// magenta stripes, so the broken effect is obvious and the scene stays readable.

varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	float stripe = step(0.5, fract((gl_FragCoord.x + gl_FragCoord.y) / 24.0));
	out_FragColor = vec4(mix(c, vec3(1.0, 0.0, 1.0), 0.6 * stripe), 1.0);
}
