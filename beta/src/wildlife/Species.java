package wildlife;

/**
 * The real animals (CC0 models from tevy.dev, see CREDITS-LICENSE.txt). Sizes are real-world metres; each animal also
 * gets its own size (0.88 - 1.12), a slight tint and its own voice pitch (Animal).
 * Kinds: LAND walks on dry ground; FLYER flies (crows by day, they also land; bats at night, always in the air);
 * WATER swims in water deep enough for it and always stays below the surface.
 */
final class Species {
    static final int LAND = 0, FLYER = 1, WATER = 2;
    static final int ANY = 0, DAY = 1, NIGHT = 2;

    final int idx;
    /** short name: folder animals/<key>/, settings <key>=, <key>Groups= ... and /wildlife spawn <key> */
    final String key, name;
    final int kind, time;
    /** animation clip names: standing, feeding (grazing / rooting / pecking), walking / swimming, running / flying fast */
    final String aIdle, aFeed, aWalk, aRun;
    /** natural speed (m/s) of the walk and run clips at playback rate 1; the clip rate follows the real speed */
    final float walkRef, runRef;
    /** usual speeds (m/s) */
    final float walk, run;
    final int defGroups, defMin, defMax;
    /** how close the player may come before they run, fly or swim off (metres; 0 = never) */
    final float shy;
    /** water species: least water depth (m); fliers: height range above the surface (m) */
    final float depth, flyLo, flyHi;
    final String[] idle, alarm;
    final float callVol, callRange, callEvery;

    boolean on = true;
    int groups, sizeMin, sizeMax;
    /** models and textures uploaded (Assets) */
    volatile boolean ready;
    volatile String problem;

    Species(int idx, String key, String name, int kind, int time, String aIdle, String aFeed, String aWalk, String aRun,
            float walkRef, float runRef, float walk, float run, int groups, int min, int max, float shy,
            float depth, float flyLo, float flyHi, String[] idle, String[] alarm, float callVol, float callRange, float callEvery) {
        this.idx = idx; this.key = key; this.name = name; this.kind = kind; this.time = time;
        this.aIdle = aIdle; this.aFeed = aFeed; this.aWalk = aWalk; this.aRun = aRun;
        this.walkRef = walkRef; this.runRef = runRef; this.walk = walk; this.run = run;
        this.defGroups = groups; this.defMin = min; this.defMax = max; this.groups = groups; this.sizeMin = min; this.sizeMax = max;
        this.shy = shy; this.depth = depth; this.flyLo = flyLo; this.flyHi = flyHi;
        this.idle = idle; this.alarm = alarm; this.callVol = callVol; this.callRange = callRange; this.callEvery = callEvery;
    }

    private static String[] s(String... a) { return a; }

    static final Species[] ALL = {
        new Species(0, "fox", "Red Fox", LAND, ANY, "idle", "graze", "walk", "trot", 1.1f, 3.2f, 1.0f, 3.6f, 1, 1, 2, 14f,
                0f, 0f, 0f, s("fox-bark-1", "fox-bark-2"), s("fox-bark-2"), 0.55f, 45f, 70f),
        new Species(1, "deer", "Roe Deer", LAND, ANY, "idle", "graze", "walk", "trot", 1.2f, 4.0f, 1.0f, 4.6f, 1, 2, 4, 20f,
                0f, 0f, 0f, s("deer-bark-2"), s("deer-bark-1"), 0.6f, 50f, 90f),
        new Species(2, "hare", "Mountain Hare", LAND, ANY, "idle", "idle", "hop", "hop", 2.2f, 4.5f, 0.9f, 5.0f, 1, 1, 3, 9f,
                0f, 0f, 0f, s(), s("hare-thump"), 0.5f, 25f, 0f),
        new Species(3, "crow", "Hooded Crow", FLYER, DAY, "idle", "peck", "idle", "fly", 0.5f, 9.0f, 0.4f, 9.0f, 1, 2, 5, 7f,
                0f, 7f, 22f, s("crow-caw-1", "crow-caw-2"), s("crow-caw-2"), 0.5f, 70f, 35f),
        new Species(4, "reindeer", "Reindeer", LAND, ANY, "idle", "graze", "walk", "trot", 1.3f, 3.8f, 1.1f, 4.2f, 1, 2, 5, 16f,
                0f, 0f, 0f, s("reindeer-grunt-1", "reindeer-grunt-2"), s("reindeer-grunt-1"), 0.55f, 40f, 60f),
        new Species(5, "pig", "Pig", LAND, ANY, "idle", "root", "walk", "walk", 0.9f, 0.9f, 0.7f, 2.2f, 1, 2, 4, 6f,
                0f, 0f, 0f, s("pig-grunt-1", "pig-grunt-2"), s("pig-squeal"), 0.5f, 35f, 45f),
        new Species(6, "cow", "Dairy Cow", LAND, DAY, "idle", "graze", "walk", "trot", 1.1f, 2.8f, 0.9f, 2.6f, 1, 2, 4, 5f,
                0f, 0f, 0f, s("cow-moo-1", "cow-moo-2"), s("cow-moo-1"), 0.6f, 70f, 70f),
        new Species(7, "moose", "Moose", LAND, ANY, "idle", "graze", "walk", "trot", 1.5f, 4.0f, 1.2f, 4.0f, 1, 1, 1, 18f,
                0f, 0f, 0f, s("moose-call"), s("moose-call"), 0.6f, 70f, 120f),
        new Species(8, "bat", "Bat", FLYER, NIGHT, "fly", "fly", "fly", "fly", 4.0f, 6.0f, 4.0f, 6.5f, 1, 3, 6, 0f,
                0f, 2.5f, 9f, s("bat-chirp"), s("bat-chirp"), 0.35f, 18f, 25f),
        new Species(9, "fish", "Reef Fish", WATER, ANY, "swim", "swim", "swim", "swim_fast", 0.5f, 1.4f, 0.45f, 1.6f, 1, 5, 9, 3f,
                1.0f, 0f, 0f, s(), s(), 0f, 0f, 0f),
        new Species(10, "shark", "Reef Shark", WATER, ANY, "swim", "swim", "swim", "swim_fast", 1.1f, 2.6f, 1.0f, 2.4f, 1, 1, 1, 0f,
                3.0f, 0f, 0f, s(), s(), 0f, 0f, 0f),
        new Species(11, "manta", "Manta Ray", WATER, ANY, "glide", "glide", "swim", "swim", 1.0f, 1.8f, 0.9f, 1.8f, 1, 1, 2, 0f,
                3.5f, 0f, 0f, s(), s(), 0f, 0f, 0f),
    };

    boolean timeOk(float daylight) {
        if (time == DAY) return daylight >= Sim.NIGHT;
        if (time == NIGHT) return daylight < Sim.NIGHT;
        return true;
    }

    static Species find(String key) {
        if (key == null) return null;
        String k = key.trim().toLowerCase(java.util.Locale.ROOT);
        for (Species sp : ALL) if (sp.key.equals(k) || sp.name.toLowerCase(java.util.Locale.ROOT).equals(k) || sp.name.toLowerCase(java.util.Locale.ROOT).replace(" ", "").equals(k)) return sp;
        if (k.equals("shark") || k.equals("reefshark")) return ALL[10];
        if (k.equals("ray") || k.equals("mantaray")) return ALL[11];
        return null;
    }
}
