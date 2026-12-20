package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;

/**
 * The height of generated ground at every spot (F3-078), in whole millimetres from integer arithmetic only, so the same
 * world seed gives the same ground on every device and in whatever order areas are built:
 * <ul>
 * <li>value noise of four octaves on a world lattice, scaled by the theme's roughness;</li>
 * <li>terraces of the theme's height: most of each step nearly flat, the rest a cliff;</li>
 * <li>within {@value #BASE_EDGE_MM} mm of an area's edge the ground is the sector's base, gentle noise without
 * terraces, and the theme comes in over the next {@value #FADE_MM} mm, so areas of different themes meet without a
 * step and the rim stays a cliff;</li>
 * <li>edges without a gate rise to a rim of cliffs {@value #RIM_RISE_MM} mm high; gates are flat pads of 4 x 4 m at the
 * base ground's height in the middle of their cell edge, shared by both areas;</li>
 * <li>paths 3 m wide run from each gate to the hub in the middle of the area, no steeper than 20 degrees, with a
 * shoulder of 2 m;</li>
 * <li>an area made from a hand-made place (F3-090, {@link PlaceRules}) is levelled to the place's floor inside its
 * footprint (flatten), lowered under it (carve) or left (keep), blending over the place's rim inside the edge.</li>
 * </ul>
 * Raise {@link #VERSION} whenever a change alters any height; {@code GroundRuleTest}'s fixed hashes fail until then.
 * Immutable; {@link #heightMm} allocates nothing.
 */
@PublicApi
public final class GroundRule {

    public static final int VERSION = 1;
    /** Metres between height samples. */
    public static final float SAMPLE_SPACING = 0.5f;
    /** The plan's cell size that the ground is made for, in metres. */
    public static final float CELL_SIZE = 32f;

    static final int SAMPLE_MM = 500;
    static final int CELL_MM = 32_000;
    static final int SAMPLES_PER_CELL = CELL_MM / SAMPLE_MM;

    static final int ONE = 1 << 16;
    private static final int[] OCTAVE_CELL = {24_000, 12_000, 6_000, 3_000};
    private static final int[] OCTAVE_AMPLITUDE = {6_000, 2_500, 900, 300};
    private static final int BASE_MM = 2_000;
    static final int BASE_ROUGHNESS = ONE * 35 / 100;
    /** Within this of an edge the ground is the base's; the theme comes in over the next {@link #FADE_MM}. */
    static final int BASE_EDGE_MM = 4_000;
    static final int FADE_MM = 4_000;
    /** Of each terrace step, the part that is nearly flat and how much of the step it rises. */
    static final int TERRACE_FLAT = ONE * 90 / 100;
    static final int TERRACE_FLAT_RISE = ONE * 10 / 100;
    static final int RIM_TOP_MM = 1_000;
    static final int RIM_RAMP_MM = 3_000;
    static final int RIM_RISE_MM = 8_000;
    /** Beside a gate the rim is open this far along the edge, and closes again over the next 1.5 m. */
    static final int PASSAGE_MM = 3_500;
    static final int PASSAGE_EDGE_MM = 5_000;
    static final int PATH_CORE_MM = 1_500;
    /** Beside a path the ground slopes over 2 m where it is within 1.5 m of the path's height, else it is cut. */
    static final int PATH_SHOULDER_MM = 2_000;
    static final int SHOULDER_RISE_MM = 1_500;
    /** A cut climbs 2.5 m a metre (68 degrees). */
    static final int CUT_GRADE = 2_500;
    static final int PAD_HALF_MM = 2_000;
    static final int PAD_BLEND_MM = 1_000;
    /** A path leaves its gate straight inwards for this far, then heads for the hub. */
    static final int GATE_LEG_MM = 4_000;
    /** The steepest a path climbs: rise over run in 16.16, tan 18 degrees (20 allowed). */
    static final int PATH_GRADE = ONE * 325 / 1000;

    private final long worldSeed;
    private final int seed;
    private final Themes themes;
    private final Places places;
    private final ThemeBands bands;

    public GroundRule(long worldSeed, Themes themes) {
        this(worldSeed, themes, Places.NONE);
    }

    /** A rule for a world that sets these hand-made places into its ground (F3-090). */
    public GroundRule(long worldSeed, Themes themes, Places places) {
        this(worldSeed, themes, places, ThemeBands.NONE);
    }

    /**
     * A rule that also picks themes by a room's depth (F3-091): a module's theme tag first, then the band of its depth,
     * then the seed.
     *
     * @throws ProcgenException if a band names a theme that is not among the themes
     */
    public GroundRule(long worldSeed, Themes themes, Places places, ThemeBands bands) {
        this.worldSeed = worldSeed;
        this.seed = (int) (mix(worldSeed) >>> 32);
        this.themes = java.util.Objects.requireNonNull(themes, "themes");
        this.places = java.util.Objects.requireNonNull(places, "places");
        this.bands = java.util.Objects.requireNonNull(bands, "bands");
        List<String> problems = new java.util.ArrayList<>();
        for (ThemeBands.Band b : bands.bands()) {
            if (themes.get(b.theme()) == null) {
                problems.add("theme band " + b.from() + " to " + b.to() + ": theme '" + b.theme()
                        + "' is not among the themes");
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cannot plan the ground", problems);
        }
    }

    /** The themes by depth this rule uses ({@link ThemeBands#NONE} if none). */
    public ThemeBands bands() {
        return bands;
    }

    /** The hand-made places this rule knows. */
    public Places places() {
        return places;
    }

    public long worldSeed() {
        return worldSeed;
    }

    public Themes themes() {
        return themes;
    }

    /**
     * The plan of room {@code room} of {@code layout}: its samples, its theme (the module's tag {@code "theme:<id>"},
     * else one picked from the seed), its gates (connections and exits; caps are rim) and its paths.
     *
     * @throws ProcgenException if the module names a theme that is not among the themes, is larger than
     *     {@link AreaModules#MAX_CELLS}, or is a place this rule does not know
     */
    public AreaPlan plan(SectorLayout layout, int room) {
        SectorLayout.Room r = layout.room(room);
        RoomModule module = r.module();
        String where = "area " + room + " of sector (" + layout.sectorX() + "," + layout.sectorZ() + ")";
        if (module.width() > AreaModules.MAX_CELLS || module.depth() > AreaModules.MAX_CELLS) {
            throw new ProcgenException("Cannot plan the ground", List.of(where + ": module '" + module.asset()
                    + "' is " + module.width() + " x " + module.depth() + " cells; at most " + AreaModules.MAX_CELLS
                    + " each way"));
        }
        Theme theme = theme(layout, r, where);
        return plan(module, theme, layout.worldCellX(r), layout.worldCellZ(r), r.turns(), layout.sectorX(),
                layout.sectorZ(), room, s -> WorldStreamer.kindOf(layout, room, s), where);
    }

    /**
     * The plan of a hand-made place alone, unturned, on the generated ground of world cell (cellX, cellZ) with this
     * theme, every gate open: the sample ground the map editor shows a place on and checks it over (F3-090). Room -1
     * of sector (0, 0).
     *
     * @throws ProcgenException if the place is not among this rule's places
     */
    public AreaPlan placePlan(String place, Theme theme, int cellX, int cellZ) {
        PlaceRules rules = places.get(place);
        if (rules == null) {
            throw new ProcgenException("Cannot plan the ground", List.of("the place '" + place
                    + "' is not among the rule's places"));
        }
        return plan(rules.module(), java.util.Objects.requireNonNull(theme, "theme"), cellX, cellZ, 0, 0, 0, -1,
                s -> RoomBuilder.Piece.DOOR, "the sample ground of " + place);
    }

    private AreaPlan plan(RoomModule module, Theme theme, int wx, int wz, int t, int sectorX, int sectorZ, int room,
            java.util.function.IntFunction<RoomBuilder.Piece> kinds, String where) {
        int minCx = Integer.MAX_VALUE;
        int maxCx = Integer.MIN_VALUE;
        int minCz = Integer.MAX_VALUE;
        int maxCz = Integer.MIN_VALUE;
        for (int c = 0; c < 4; c++) {
            int i = (c & 1) == 0 ? 0 : module.width() - 1;
            int j = (c & 2) == 0 ? 0 : module.depth() - 1;
            minCx = Math.min(minCx, wx + RoomGrid.turnX(i, j, t));
            maxCx = Math.max(maxCx, wx + RoomGrid.turnX(i, j, t));
            minCz = Math.min(minCz, wz + RoomGrid.turnZ(i, j, t));
            maxCz = Math.max(maxCz, wz + RoomGrid.turnZ(i, j, t));
        }
        int minSx = minCx * SAMPLES_PER_CELL - SAMPLES_PER_CELL / 2;
        int minSz = minCz * SAMPLES_PER_CELL - SAMPLES_PER_CELL / 2;
        int samplesX = (maxCx - minCx + 1) * SAMPLES_PER_CELL + 1;
        int samplesZ = (maxCz - minCz + 1) * SAMPLES_PER_CELL + 1;
        List<AreaPlan.Gate> gates = new ArrayList<>();
        for (int s = 0; s < module.socketCount(); s++) {
            RoomBuilder.Piece kind = kinds.apply(s);
            if (kind == RoomBuilder.Piece.CAP) {
                continue;
            }
            RoomSocket socket = module.socket(s);
            int q = t & 3;
            int side = socket.side();
            int lx = socket.cellX() * CELL_MM + RoomGrid.stepX(side) * (CELL_MM / 2);
            int lz = socket.cellZ() * CELL_MM + RoomGrid.stepZ(side) * (CELL_MM / 2);
            int x = wx * CELL_MM + COS[q] * lx + SIN[q] * lz;
            int z = wz * CELL_MM - SIN[q] * lx + COS[q] * lz;
            gates.add(new AreaPlan.Gate(x, z, (side + q) & 3, baseHeight(x, z), kind));
        }
        List<AreaPlan.Path> paths = new ArrayList<>();
        for (int a = 0; a < gates.size(); a++) {
            for (int b = a + 1; b < gates.size(); b++) {
                paths.add(new AreaPlan.Path(a, b));
            }
        }
        int hubX = (minSx * SAMPLE_MM + (minSx + samplesX - 1) * SAMPLE_MM) / 2;
        int hubZ = (minSz * SAMPLE_MM + (minSz + samplesZ - 1) * SAMPLE_MM) / 2;
        int hubHeight = hubHeight(gates, hubX, hubZ);
        AreaPlan.Place place = null;
        if (module.hasTag(PlaceRules.TAG)) {
            PlaceRules rules = places.get(module.asset());
            if (rules == null) {
                throw new ProcgenException("Cannot plan the ground", List.of(where + ": the place '" + module.asset()
                        + "' is not among the rule's places (areas.json's \"places\")"));
            }
            int q = t & 3;
            int fx = rules.footMinXMm();
            int fz = rules.footMinZMm();
            place = new AreaPlan.Place(rules, wx * CELL_MM + COS[q] * fx + SIN[q] * fz,
                    wz * CELL_MM - SIN[q] * fx + COS[q] * fz, q, hubHeight + rules.baseMm);
        }
        return new AreaPlan(sectorX, sectorZ, room, theme, minSx, minSz, samplesX, samplesZ, gates, paths, hubX, hubZ,
                hubHeight, place);
    }

    private Theme theme(SectorLayout layout, SectorLayout.Room r, String where) {
        for (String tag : r.module().tags()) {
            if (tag.startsWith("theme:")) {
                String id = tag.substring(6);
                Theme theme = themes.get(id);
                if (theme == null) {
                    throw new ProcgenException("Cannot plan the ground", List.of(where + ": theme '" + id
                            + "' is not among the themes"));
                }
                return theme;
            }
        }
        String banded = bands.themeAt(r.depth());
        if (banded != null) {
            return themes.get(banded);
        }
        long h = mix(worldSeed ^ mix(layout.sectorX() * 0x9E3779B97F4A7C15L + layout.sectorZ()) ^ r.index() * 31L);
        return themes.list().get((int) Math.floorMod(h, (long) themes.size()));
    }

    /** The hub's height: the gates' mean, moved so that no path to it is steeper than {@link #PATH_GRADE}. */
    private static int hubHeight(List<AreaPlan.Gate> gates, int hubX, int hubZ) {
        if (gates.isEmpty()) {
            return BASE_MM;
        }
        long sum = 0;
        long lo = Long.MIN_VALUE;
        long hi = Long.MAX_VALUE;
        for (AreaPlan.Gate g : gates) {
            sum += g.heightMm();
            int ix = g.xMm() - RoomGrid.stepX(g.side()) * GATE_LEG_MM;
            int iz = g.zMm() - RoomGrid.stepZ(g.side()) * GATE_LEG_MM;
            long run = GATE_LEG_MM + isqrt(sq(hubX - ix) + sq(hubZ - iz)) - PAD_HALF_MM;
            long rise = run * PATH_GRADE >> 16;
            lo = Math.max(lo, g.heightMm() - rise);
            hi = Math.min(hi, g.heightMm() + rise);
        }
        long mean = Math.floorDiv(sum, gates.size());
        if (lo > hi) {
            return (int) Math.floorDiv(lo + hi, 2);
        }
        return (int) Math.max(lo, Math.min(hi, mean));
    }

    /** Height in millimetres of world sample (ix, iz) inside {@code area}; constant time, no allocation. */
    public int heightMm(AreaPlan area, int ix, int iz) {
        return (int) sample(area, ix, iz);
    }

    /**
     * The height (low 32 bits) and how much of a path or pad the spot is, 0 to {@link #ONE} (high 32 bits), of world
     * sample (ix, iz) inside {@code area}.
     */
    long sample(AreaPlan area, int ix, int iz) {
        int x = ix * SAMPLE_MM;
        int z = iz * SAMPLE_MM;
        int minX = area.minSampleX() * SAMPLE_MM;
        int minZ = area.minSampleZ() * SAMPLE_MM;
        int maxX = (area.minSampleX() + area.samplesX() - 1) * SAMPLE_MM;
        int maxZ = (area.minSampleZ() + area.samplesZ() - 1) * SAMPLE_MM;
        int toPlusZ = maxZ - z;
        int toPlusX = maxX - x;
        int toMinusZ = z - minZ;
        int toMinusX = x - minX;
        int edge = Math.min(Math.min(toPlusZ, toPlusX), Math.min(toMinusZ, toMinusX));

        // the theme, giving way to the base near the edges
        int fade = edge >= BASE_EDGE_MM + FADE_MM ? ONE
                : Math.max(0, (int) ((long) (edge - BASE_EDGE_MM) * ONE / FADE_MM));
        Theme theme = area.theme();
        int roughness = BASE_ROUGHNESS + (int) ((long) (fixed(theme.roughness()) - BASE_ROUGHNESS) * fade >> 16);
        int raw = raw(x, z, roughness);
        int h = raw + (int) ((long) (terraces(raw, mm(theme.terraceHeight())) - raw) * fade >> 16);

        // the rim of cliffs, open beside the gates
        int rim = 0;
        rim = Math.max(rim, rimWeight(area, RoomGrid.PLUS_Z, toPlusZ, x));
        rim = Math.max(rim, rimWeight(area, RoomGrid.PLUS_X, toPlusX, z));
        rim = Math.max(rim, rimWeight(area, RoomGrid.MINUS_Z, toMinusZ, x));
        rim = Math.max(rim, rimWeight(area, RoomGrid.MINUS_X, toMinusX, z));
        h += (int) ((long) RIM_RISE_MM * rim >> 16);

        // the paths from the gates to the hub
        int pathDistance = Integer.MAX_VALUE;
        int pathHeight = 0;
        List<AreaPlan.Gate> gates = area.gates();
        for (int g = 0; g < gates.size(); g++) {
            AreaPlan.Gate gate = gates.get(g);
            int ox = RoomGrid.stepX(gate.side());
            int oz = RoomGrid.stepZ(gate.side());
            int innerX = gate.xMm() - ox * GATE_LEG_MM;
            int innerZ = gate.zMm() - oz * GATE_LEG_MM;
            // the leg: straight in from the gate
            long leg = segment(x, z, gate.xMm(), gate.zMm(), innerX, innerZ);
            int legDistance = (int) (leg >>> 32);
            if (legDistance < PATH_CORE_MM + PATH_SHOULDER_MM) {
                if (legDistance < pathDistance) {
                    pathDistance = legDistance;
                    int along = (int) ((long) (int) leg * GATE_LEG_MM >> 16);
                    pathHeight = profile(gate, area, along);
                }
            }
            long run = segment(x, z, innerX, innerZ, area.hubXMm(), area.hubZMm());
            int runDistance = (int) (run >>> 32);
            if (runDistance < PATH_CORE_MM + PATH_SHOULDER_MM) {
                if (runDistance < pathDistance) {
                    pathDistance = runDistance;
                    int length = isqrt(sq(area.hubXMm() - innerX) + sq(area.hubZMm() - innerZ));
                    int along = GATE_LEG_MM + (int) ((long) (int) run * length >> 16);
                    pathHeight = profile(gate, area, along);
                }
            }
        }
        int pathWeight = pathDistance == Integer.MAX_VALUE ? 0 : pathWeight(pathDistance, Math.abs(pathHeight - h));
        h += (int) ((long) (pathHeight - h) * pathWeight >> 16);

        // the pads at the gates
        for (int g = 0; g < gates.size(); g++) {
            AreaPlan.Gate gate = gates.get(g);
            int ox = RoomGrid.stepX(gate.side());
            int oz = RoomGrid.stepZ(gate.side());
            int dx = x - gate.xMm();
            int dz = z - gate.zMm();
            int inward = -(dx * ox + dz * oz);
            int across = Math.abs(dx * oz - dz * ox);
            int outside = Math.max(Math.max(0, across - PAD_HALF_MM), Math.max(0, inward - PAD_HALF_MM));
            if (inward < 0 || outside >= PAD_BLEND_MM) {
                continue;
            }
            int w = ONE - smooth((int) ((long) outside * ONE / PAD_BLEND_MM));
            h += (int) ((long) (gate.heightMm() - h) * w >> 16);
            pathWeight = Math.max(pathWeight, w);
        }

        // a hand-made place: levelled or lowered inside its footprint, blending over its rim
        AreaPlan.Place place = area.place();
        if (place != null && place.rules().ground != PlaceRules.Ground.KEEP) {
            int inside = place.insideMm(x, z);
            if (inside > 0) {
                PlaceRules rules = place.rules();
                int w = rules.rimMm == 0 || inside >= rules.rimMm ? ONE
                        : smooth((int) ((long) inside * ONE / rules.rimMm));
                int target = rules.ground == PlaceRules.Ground.CARVE ? place.floorMm() - rules.depthMm
                        : place.floorMm();
                h += (int) ((long) (target - h) * w >> 16);
            }
        }
        return ((long) pathWeight << 32) | (h & 0xffffffffL);
    }

    /** Whether world sample (ix, iz) lies inside the footprint of {@code area}'s place, if it has one. */
    static boolean inPlace(AreaPlan area, int ix, int iz) {
        return area.place() != null && area.place().insideMm(ix * SAMPLE_MM, iz * SAMPLE_MM) >= 0;
    }

    /** The path's height {@code along} millimetres from the gate: the pad's height, then straight to the hub's. */
    private static int profile(AreaPlan.Gate gate, AreaPlan area, int along) {
        if (along <= PAD_HALF_MM) {
            return gate.heightMm();
        }
        int ix = gate.xMm() - RoomGrid.stepX(gate.side()) * GATE_LEG_MM;
        int iz = gate.zMm() - RoomGrid.stepZ(gate.side()) * GATE_LEG_MM;
        int total = GATE_LEG_MM + isqrt(sq(area.hubXMm() - ix) + sq(area.hubZMm() - iz)) - PAD_HALF_MM;
        if (total <= 0) {
            return gate.heightMm();
        }
        long t = Math.min(ONE, (long) (along - PAD_HALF_MM) * ONE / total);
        return gate.heightMm() + (int) ((long) (area.hubHeightMm() - gate.heightMm()) * t >> 16);
    }

    /**
     * 1 in the path's core, falling evenly to 0 across the shoulder: 2 m wide where the ground beside is within
     * {@link #SHOULDER_RISE_MM} of the path, else as wide as a cut of {@link #CUT_GRADE} needs.
     */
    static int pathWeight(int distance, int rise) {
        if (distance <= PATH_CORE_MM) {
            return ONE;
        }
        int width = rise <= SHOULDER_RISE_MM ? PATH_SHOULDER_MM
                : Math.max(SAMPLE_MM, Math.min(PATH_SHOULDER_MM, (int) ((long) rise * 1000 / CUT_GRADE)));
        int out = distance - PATH_CORE_MM;
        return out >= width ? 0 : (int) ((long) (width - out) * ONE / width);
    }

    /** How much rim the edge on {@code side} raises at {@code distance} from it, {@code along} it (x or z). */
    private static int rimWeight(AreaPlan area, int side, int distance, int along) {
        if (distance >= RIM_TOP_MM + RIM_RAMP_MM) {
            return 0;
        }
        int w = distance <= RIM_TOP_MM ? ONE
                : (int) ((long) (RIM_TOP_MM + RIM_RAMP_MM - distance) * ONE / RIM_RAMP_MM);
        List<AreaPlan.Gate> gates = area.gates();
        for (int g = 0; g < gates.size(); g++) {
            AreaPlan.Gate gate = gates.get(g);
            if (gate.side() != side) {
                continue;
            }
            int gateAlong = side == RoomGrid.PLUS_Z || side == RoomGrid.MINUS_Z ? gate.xMm() : gate.zMm();
            int lateral = Math.abs(along - gateAlong);
            if (lateral <= PASSAGE_MM) {
                return 0;
            }
            if (lateral < PASSAGE_EDGE_MM) {
                w = (int) ((long) w * (lateral - PASSAGE_MM) / (PASSAGE_EDGE_MM - PASSAGE_MM));
            }
        }
        return w;
    }

    /** The ground at a gate: the base's noise, without terraces, rim or paths. */
    int baseHeight(int x, int z) {
        return raw(x, z, BASE_ROUGHNESS);
    }

    /** Noise scaled by {@code roughness} (16.16), without terraces. */
    private int raw(int x, int z, int roughness) {
        long sum = 0;
        for (int o = 0; o < OCTAVE_CELL.length; o++) {
            sum += (long) noise(x, z, OCTAVE_CELL[o], o) * OCTAVE_AMPLITUDE[o] >> 16;
        }
        return BASE_MM + (int) (sum * roughness >> 16);
    }

    /** Most of each step rises gently and the rest steeply: shelves and cliffs. */
    static int terraces(int h, int terrace) {
        int step = Math.floorDiv(h, terrace);
        int u = (int) ((long) (h - step * terrace) * ONE / terrace);
        int v = u < TERRACE_FLAT ? (int) ((long) u * TERRACE_FLAT_RISE / TERRACE_FLAT)
                : TERRACE_FLAT_RISE + (int) ((long) (u - TERRACE_FLAT) * (ONE - TERRACE_FLAT_RISE)
                        / (ONE - TERRACE_FLAT));
        return step * terrace + (int) ((long) v * terrace >> 16);
    }

    /** -65536 to 65536 at x, z with lattice cells of {@code cell} millimetres. */
    private int noise(int x, int z, int cell, int octave) {
        int ix = Math.floorDiv(x, cell);
        int iz = Math.floorDiv(z, cell);
        int fx = smooth((int) ((long) (x - ix * cell) * ONE / cell));
        int fz = smooth((int) ((long) (z - iz * cell) * ONE / cell));
        int a = corner(ix, iz, octave);
        int b = corner(ix + 1, iz, octave);
        int c = corner(ix, iz + 1, octave);
        int d = corner(ix + 1, iz + 1, octave);
        int top = a + (int) ((long) (b - a) * fx >> 16);
        int bottom = c + (int) ((long) (d - c) * fx >> 16);
        return top + (int) ((long) (bottom - top) * fz >> 16);
    }

    private int corner(int ix, int iz, int octave) {
        int h = seed * 0x27d4eb2d ^ ix * 0x165667b1 ^ iz * 0x9e3779b1 ^ octave * 0x85ebca6b;
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        h *= 0x297a2d39;
        h ^= h >>> 15;
        return (h & 0x1ffff) - ONE;
    }

    /** 3t² - 2t³ for t in 0 to 65536. */
    static int smooth(int t) {
        long c = Math.max(0, Math.min(ONE, t));
        long t2 = c * c >> 16;
        return (int) (t2 * (3L * ONE - 2L * c) >> 16);
    }

    /**
     * The distance (high 32 bits, mm) from (x, z) to the segment from a to b, and where along it the nearest point
     * lies (low 32 bits, 0 to {@link #ONE}).
     */
    static long segment(int x, int z, int ax, int az, int bx, int bz) {
        long dx = bx - ax;
        long dz = bz - az;
        long px = x - ax;
        long pz = z - az;
        long length2 = dx * dx + dz * dz;
        long t = length2 == 0 ? 0 : Math.max(0, Math.min(ONE, (px * dx + pz * dz) * ONE / length2));
        long cx = ax + (dx * t >> 16);
        long cz = az + (dz * t >> 16);
        int distance = isqrt(sq(x - cx) + sq(z - cz));
        return ((long) distance << 32) | t;
    }

    static long sq(long v) {
        return v * v;
    }

    /** The whole square root, exact (the double's estimate is corrected in integers). */
    static int isqrt(long v) {
        if (v <= 0) {
            return 0;
        }
        long r = (long) Math.sqrt((double) v);
        while (r * r > v) {
            r--;
        }
        while ((r + 1) * (r + 1) <= v) {
            r++;
        }
        return (int) r;
    }

    private static int fixed(float f) {
        return Math.round(f * ONE);
    }

    private static int mm(float metres) {
        return Math.round(metres * 1000f);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private static final int[] COS = {1, 0, -1, 0};
    private static final int[] SIN = {0, 1, 0, -1};
}
