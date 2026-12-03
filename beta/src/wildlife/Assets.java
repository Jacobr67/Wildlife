package wildlife;

import com.badlogic.gdx.graphics.Pixmap;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Loads the animals from the mod folder (animals/<key>/lod0-2.wm, color0-2.jpg, normal0-2.png). Files are read and
 * decoded on a background thread; GL uploads happen on the render thread a few per frame (Renderer.uploadSome), so the
 * game never stalls for long. A species becomes ready (may appear) once all its levels of detail are on the GPU.
 */
final class Assets {
    private Assets() {}

    static final int LODS = 3;

    /** per species and LOD: the CPU model (kept for its skeleton and clips; vertex data is dropped after upload) */
    static final Model[][] MODEL = new Model[Species.ALL.length][LODS];
    /** decoded pixels waiting for upload */
    static final ConcurrentLinkedQueue<Pending> PENDING = new ConcurrentLinkedQueue<>();
    private static volatile Thread loader;
    static volatile String status = "not loaded";
    static volatile int loadedSpecies, failedSpecies;

    static final class Pending {
        final Species sp; final int lod; final Model model; Pixmap color, normal;
        Pending(Species sp, int lod, Model model) { this.sp = sp; this.lod = lod; this.model = model; }
    }

    // ------------------------------------------------------------------ facts for the simulation (fallbacks until loaded)

    static float duration(Species sp, String clip) {
        Model m = MODEL[sp.idx][0];
        if (m == null || clip == null) return 1f;
        Model.Clip c = m.clip(clip);
        return c == null ? 1f : c.duration;
    }
    static float length(Species sp) { Model m = MODEL[sp.idx][0]; return m == null ? 1f : Math.max(0.1f, m.length); }
    static float minY(Species sp) { Model m = MODEL[sp.idx][0]; return m == null ? TEST_MIN[sp.idx] : m.minY; }
    static float maxY(Species sp) { Model m = MODEL[sp.idx][0]; return m == null ? TEST_MAX[sp.idx] : m.maxY; }
    /** rough body extents used before the models are read (and by the offline simulation test) */
    static final float[] TEST_MIN = {0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -0.05f, -0.07f, -0.33f, -0.2f};
    static final float[] TEST_MAX = {0.61f, 1.24f, 0.46f, 0.27f, 2.0f, 0.78f, 1.5f, 2.45f, 0.05f, 0.07f, 0.33f, 0.2f};

    // ------------------------------------------------------------------ loading

    static synchronized void startLoading(File modDir) {
        if (loader != null) return;
        final File base = new File(modDir, "animals");
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            for (Species sp : Species.ALL) {
                try {
                    File dir = new File(base, sp.key);
                    for (int lod = 0; lod < LODS; lod++) {
                        Model m = Model.read(Files.readAllBytes(new File(dir, "lod" + lod + ".wm").toPath()));
                        Pending p = new Pending(sp, lod, m);
                        p.color = pixmap(new File(dir, "color" + lod + ".jpg"), lod == 0 ? Config.textureSize : Config.textureSize / 2);
                        p.normal = pixmap(new File(dir, "normal" + lod + ".png"), lod == 0 ? Config.textureSize / 2 : Config.textureSize / 4);
                        MODEL[sp.idx][lod] = m;
                        PENDING.add(p);
                    }
                    status = "read " + sp.name;
                } catch (Throwable e) {
                    sp.problem = e.toString(); failedSpecies++;
                    edenmod.api.ModApi.warn(WildlifeMod.ID, sp.name + " could not be loaded: " + e);
                }
            }
            status = "files read in " + (System.nanoTime() - t0) / 1_000_000 + " ms";
        }, "Wildlife asset loader");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        loader = t;
        t.start();
    }

    /** decode; halve while larger than maxSize (the textureSize setting) */
    static Pixmap pixmap(File f, int maxSize) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        Pixmap p = new Pixmap(b, 0, b.length);
        while (maxSize >= 64 && Math.max(p.getWidth(), p.getHeight()) > maxSize) {
            Pixmap h = new Pixmap(p.getWidth() / 2, p.getHeight() / 2, p.getFormat());
            h.drawPixmap(p, 0, 0, p.getWidth(), p.getHeight(), 0, 0, h.getWidth(), h.getHeight());
            p.dispose(); p = h;
        }
        return p;
    }

    static boolean loading() { return loader != null && loader.isAlive(); }
}
