package wildlife;

/**
 * ALL use of the game's own (obfuscated) classes in one place. Names are for game build be41d0ea... (the 1.11d beta build
 * differs only in say()) and are re-checked offline by tools/CheckRefs.java at build time. Read-only, except the one-time
 * removal of animals left over from Wildlife 1.x (removeLegacy).
 *   u.fT world  u.Z player (.ak position, .aZ removed, .bY chat)  u.fH daylight (1 day .. 0 night)
 *   u.u  camera of the frame (render space)  u.F floating origin: render position = world position + u.F
 *   u.fc the game's normal rotation for the G-buffer   l.e player camera   aj.A / aj.a sound on / volume
 *   world.ae .entityManager (c.bf .managedEntities: h.q .d() = all values)  .isPersistent  .getHauteurAt(x, yFrom, z)
 *            .getTerrain(x, z, true) building lot  .island.generator (world.c.n: .a coarse / .d smooth land height)
 *   world.g.hauteurEau() water level
 */
final class GameBridge {
    private GameBridge() {}

    static net.osaris.alchemist.world.ae world() { return net.osaris.alchemist.u.fT; }

    static boolean inWorld() {
        net.osaris.alchemist.c.x p = net.osaris.alchemist.u.Z;
        return world() != null && p != null && !p.aZ;
    }

    /** animals only in normal saved worlds (not menus, tutorials or server-side copies) */
    static boolean animalWorld() {
        net.osaris.alchemist.world.ae w = world();
        return w != null && w.isPersistent && !(w instanceof net.osaris.alchemist.world.al) && w.entityManager != null;
    }

    static com.badlogic.gdx.graphics.Camera renderCamera() { return net.osaris.alchemist.u.u; }
    static com.badlogic.gdx.math.Vector3 origin() { return net.osaris.alchemist.u.F; }
    static float[] normalRot() { com.badlogic.gdx.math.Matrix3 m = net.osaris.alchemist.u.fc; return m == null ? null : m.val; }

    // ------------------------------------------------------------------ Wildlife 1.x leftovers

    /**
     * Wildlife 1.0 - 1.3 made its animals as non-saved world pieces with odd ids from 2,000,000,001 to 2,140,000,000.
     * They were never saved, so a save cannot contain them; if a world still holds any (for example the mod was replaced
     * while the game ran), they are marked removed here, once per world, and the game drops them as usual.
     */
    static int removeLegacy() {
        net.osaris.alchemist.world.ae w = world();
        if (w == null || w.entityManager == null) return 0;
        int n = 0;
        n += removeFrom(w.entityManager.managedEntities);
        n += removeFrom(w.entityManager.entitiesToAdd);
        return n;
    }

    private static int removeFrom(net.osaris.alchemist.h.q<net.osaris.alchemist.c.be> list) {
        if (list == null) return 0;
        int n = 0;
        for (Object o : list.d()) {
            if (!(o instanceof net.osaris.alchemist.d.c)) continue;
            net.osaris.alchemist.d.c c = (net.osaris.alchemist.d.c) o;
            long id = c.A;
            if (id >= 2_000_000_001L && id <= 2_140_000_000L && (id & 1L) == 1L && !c.aZ) { c.aZ = true; n++; }
        }
        return n;
    }

    // ------------------------------------------------------------------ the world, for Sim

    static final class GameEnv implements Env {
        public float ground(float x, float z, float yFrom) {
            net.osaris.alchemist.world.ae w = world();
            if (w == null) return Float.NaN;
            float g = w.getHauteurAt(x, yFrom, z);                 // surface in whole metres (terrain cells and blocks)
            if (g == 1.0f || g == 0.0f) return Float.NaN;           // area not loaded (yet)
            try {                                                   // untouched land: the generator's smooth height, as the game does for the player
                net.osaris.alchemist.world.c.n gen = w.island == null ? null : w.island.generator;
                if (gen != null && (float) gen.a(x, z, 1) == g) {
                    float fine = (float) gen.d(x, z, 1);
                    if (fine >= g - 1f && fine < g + 1f) return fine;
                }
            } catch (Throwable ignored) {}
            return g;
        }
        public float water() { return net.osaris.alchemist.world.g.hauteurEau() - 2f; }
        public boolean lot(float x, float z) { net.osaris.alchemist.world.ae w = world(); return w != null && w.getTerrain(x, z, true) != null; }
        public float daylight() { return net.osaris.alchemist.u.fH; }
        public float px() { return net.osaris.alchemist.u.Z.ak.x; }
        public float py() { return net.osaris.alchemist.u.Z.ak.y; }
        public float pz() { return net.osaris.alchemist.u.Z.ak.z; }
        public float camX() { com.badlogic.gdx.graphics.PerspectiveCamera c = net.osaris.alchemist.l.e; return c == null ? 0f : c.direction.x; }
        public float camZ() { com.badlogic.gdx.graphics.PerspectiveCamera c = net.osaris.alchemist.l.e; return c == null ? 0f : c.direction.z; }
    }

    // ------------------------------------------------------------------ misc

    static boolean soundOn() { return net.osaris.alchemist.aj.A; }
    static float soundVolume() { return net.osaris.alchemist.aj.a; }
    static float[] cameraDir() {
        com.badlogic.gdx.graphics.PerspectiveCamera c = net.osaris.alchemist.l.e;
        return c == null ? null : new float[]{c.direction.x, c.direction.y, c.direction.z};
    }
    static float[] playerHead() {
        net.osaris.alchemist.c.x p = net.osaris.alchemist.u.Z;
        return p == null ? null : new float[]{p.ak.x, p.ak.y + 1.6f, p.ak.z};
    }

    static void say(String msg) {
        try {
            net.osaris.alchemist.c.x p = net.osaris.alchemist.u.Z;
            if (p != null && p.bY != null) p.bY.message(msg); else net.osaris.alchemist.i.h.e(msg);
        } catch (Throwable ignored) {}
    }
}
