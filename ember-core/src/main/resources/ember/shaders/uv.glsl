// Ember3D shader chunk "ember/uv.glsl" (F3-011): texture coordinate helpers, any stage. Uses the built-in u_time.

// Texture coordinates scrolling at `speed` UV units per second (lava, conveyors, water).
vec2 ember_scrollUV(vec2 uv, vec2 speed)
{
	return uv + speed * u_time;
}

// The cell `frame` of a flipbook texture with columns x rows cells, read left to right and top to bottom.
vec2 ember_flipbook(vec2 uv, float columns, float rows, float frame)
{
	float f = floor(mod(frame, columns * rows));
	vec2 cell = vec2(mod(f, columns), rows - 1.0 - floor(f / columns));
	return (cell + uv) / vec2(columns, rows);
}

// Texture coordinates for a mesh without them (F3-016): the world position projected onto the axis plane the normal
// faces most, in world units (one texture repeat per unit before scaling).
vec2 ember_projectedUV(vec3 position, vec3 normal)
{
	vec3 a = abs(normal);
	if (a.y >= a.x && a.y >= a.z) {
		return position.xz;
	}
	return a.x >= a.z ? position.zy : position.xy;
}
