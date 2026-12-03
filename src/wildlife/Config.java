package wildlife;

import edenmod.api.ModApi;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Properties;

/** wildlife.properties in the mod folder (defaults below are used for anything missing). */
final class Config {
    private Config() {}

    static int maxAnimals = 48;
    static boolean sounds = true, individual = true;
    static float volume = 0.25f, callScale = 1f, shyScale = 1f;
    static float spawnMin = 40f, spawnMax = 80f, removeDistance = 120f, flyerRemove = 170f, waterRemove = 110f;
    static float drawDistance = 160f, lod1 = 25f, lod2 = 60f;
    static int textureSize = 2048;

    static File file() { File d = ModApi.modFolder(WildlifeMod.ID); return new File(d == null ? new File(".") : d, "wildlife.properties"); }

    static void load() {
        Properties p = new Properties();
        File f = file();
        if (f.isFile()) {
            try (InputStream in = new FileInputStream(f)) { p.load(in); }
            catch (Exception e) { ModApi.warn(WildlifeMod.ID, "could not read " + f + ": " + e); }
        }
        apply(p);
    }

    static void apply(Properties p) {
        maxAnimals = (int) num(p, "maxAnimals", 48, 0, 200);
        sounds = bool(p, "sounds", true);
        volume = num(p, "soundVolume", 0.25f, 0f, 1f);
        callScale = num(p, "callInterval", 1f, 0.3f, 5f);
        individual = bool(p, "individualLooks", true);
        shyScale = num(p, "shyness", 1f, 0f, 3f);
        spawnMin = num(p, "spawnDistanceMin", 40f, 20f, 100f);
        spawnMax = Math.max(spawnMin + 5f, num(p, "spawnDistanceMax", 80f, 25f, 120f));
        removeDistance = Math.max(spawnMax + 20f, num(p, "removeDistance", 120f, 50f, 300f));
        flyerRemove = Math.max(spawnMax + 40f, num(p, "flyerRemoveDistance", 170f, 60f, 300f));
        waterRemove = Math.max(spawnMax + 15f, num(p, "waterRemoveDistance", 110f, 50f, 300f));
        drawDistance = num(p, "drawDistance", 160f, 40f, 400f);
        lod1 = num(p, "detailDistance1", 25f, 5f, 200f);
        lod2 = Math.max(lod1 + 5f, num(p, "detailDistance2", 60f, 10f, 400f));
        int ts = (int) num(p, "textureSize", 2048, 256, 2048);
        textureSize = Integer.highestOneBit(ts);
        for (Species sp : Species.ALL) {
            sp.on = bool(p, sp.key, true);
            sp.groups = (int) num(p, sp.key + "Groups", sp.defGroups, 0, 4);
            sp.sizeMin = (int) num(p, sp.key + "SizeMin", sp.defMin, 1, 12);
            sp.sizeMax = Math.max(sp.sizeMin, (int) num(p, sp.key + "SizeMax", sp.defMax, 1, 12));
        }
    }

    static float num(Properties p, String k, float def, float lo, float hi) {
        try { float v = Float.parseFloat(p.getProperty(k, "" + def).trim()); return Float.isNaN(v) ? def : Math.max(lo, Math.min(hi, v)); }
        catch (Exception e) { return def; }
    }

    static boolean bool(Properties p, String k, boolean def) {
        String v = p.getProperty(k);
        return v == null ? def : v.trim().equalsIgnoreCase("true") || v.trim().equals("1") || v.trim().equalsIgnoreCase("yes");
    }
}
