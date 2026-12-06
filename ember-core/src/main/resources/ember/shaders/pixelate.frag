
// Ember3D - ember.pixelate
// Enhanced pixel-art post-processing shader
//
// Features:
// - Perceptual palette matching
// - Ordered Bayer dithering
// - Configurable posterization
// - Saturation adjustment
// - Palette quantization
// - Crisp nearest-neighbour pixel rendering

varying vec2 v_uv;

// 4x4 Bayer ordered dithering matrix
float bayer4(vec2 p)
{
    int x = int(mod(p.x, 4.0));
    int y = int(mod(p.y, 4.0));

    int index = x + y * 4;

    float matrix[16];

    matrix[0]  = 0.0;
    matrix[1]  = 8.0;
    matrix[2]  = 2.0;
    matrix[3]  = 10.0;

    matrix[4]  = 12.0;
    matrix[5]  = 4.0;
    matrix[6]  = 14.0;
    matrix[7]  = 6.0;

    matrix[8]  = 3.0;
    matrix[9]  = 11.0;
    matrix[10] = 1.0;
    matrix[11] = 9.0;

    matrix[12] = 15.0;
    matrix[13] = 7.0;
    matrix[14] = 13.0;
    matrix[15] = 5.0;

    return (matrix[index] / 16.0) - 0.5;
}

// Approximate perceptual RGB distance
float colorDistance(vec3 a, vec3 b)
{
    vec3 diff = a - b;

    return dot(diff * diff, vec3(0.30, 0.59, 0.11));
}

// Adjust saturation
vec3 adjustSaturation(vec3 color, float amount)
{
    float gray = dot(color, vec3(0.299, 0.587, 0.114));
    return mix(vec3(gray), color, amount);
}

// Find nearest palette color
vec3 nearestPalette(vec3 color)
{
    vec3 best = color;
    float bestDistance = 1e9;

    for (int i = 0; i < 64; i++)
    {
        if (float(i) >= u_paletteSize)
            break;

        vec3 paletteColor = texture(
            u_palette,
            vec2((float(i) + 0.5) / u_paletteSize, 0.5)
        ).rgb;

        float distance = colorDistance(color, paletteColor);

        if (distance < bestDistance)
        {
            bestDistance = distance;
            best = paletteColor;
        }
    }

    return best;
}

void main()
{
    // Sample pixelated source
    vec3 color = texture(u_source, v_uv).rgb;

    // Saturation adjustment
    color = adjustSaturation(color, 1.15);

    // Ordered dithering
    // Uses the pixel grid rather than screen-space UVs.
    float dither = bayer4(gl_FragCoord.xy) / 255.0;

    color += dither;

    // Posterization
    if (u_colorLevels >= 2.0)
    {
        float steps = u_colorLevels - 1.0;

        color = floor(
            clamp(color, 0.0, 1.0) * steps + 0.5
        ) / steps;
    }

    color = clamp(color, 0.0, 1.0);

    // Palette quantization
    if (u_paletteSize >= 1.0)
    {
        color = nearestPalette(color);
    }

    out_FragColor = vec4(color, 1.0);
}
