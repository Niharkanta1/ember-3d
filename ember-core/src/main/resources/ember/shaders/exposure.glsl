// Ember3D shader chunk "ember/exposure.glsl" (F3-153): from screen colours to light and back, and how bright the
// picture is taken. For post effects with the feature "hdr", whose u_source has screen colours that go above 1.

uniform float u_emberStops;
uniform float u_emberAutoShare;         // how much of the exposure found by itself counts, 0 to 1
uniform sampler2D u_emberAdapted;       // one pixel: that exposure in stops

vec3 ember_toLight(vec3 screen)
{
	return pow(max(screen, vec3(0.0)), vec3(2.2));
}

vec3 ember_toScreen(vec3 light)
{
	return pow(max(light, vec3(0.0)), vec3(1.0 / 2.2));
}

// What light is multiplied by before the tone mapping.
float ember_exposure()
{
	return exp2(u_emberStops + u_emberAutoShare * texture(u_emberAdapted, vec2(0.5)).r);
}
