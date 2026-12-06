// Ember3D built-in post effect "ember.vignette" (F3-014): blends towards u_color away from the centre. The distance
// is corrected for the window's aspect ratio and is 1 at the corners; the blend starts at u_radius and is complete
// u_softness further out, at u_strength.

varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	float aspect = u_screenSize.x / u_screenSize.y;
	vec2 d = (v_uv - 0.5) * vec2(aspect, 1.0);
	float r = length(d) / length(vec2(0.5 * aspect, 0.5));
	float v = smoothstep(u_radius, u_radius + max(u_softness, 0.0001), r) * u_strength;
	out_FragColor = vec4(mix(c, u_color.rgb, clamp(v, 0.0, 1.0)), 1.0);
}
