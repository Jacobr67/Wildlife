package wildlife;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The animals' life: where groups appear (out of sight, on dry land, in deep enough water or in the air), how they wander,
 * feed, flee and leave, and which animation each one plays. No game objects: the Renderer draws them, Sounds voices them.
 * Hard rules, checked at the end of every step (see clampAll): land animals stand on the ground; fliers in the air stay at
 * least 0.3 m above the ground and the water; water animals stay completely below the water surface and above the bottom.
 */
final class Sim {
    static final float NIGHT = 0.3f;
    static final float PI = (float) Math.PI, TWO_PI = 2f * PI;

    interface Ear {
        void call(Animal a);
        void startle(Animal a);
    }

    final List<Group> groups = new ArrayList<>();
    final Random rnd;
    float spawnT = 2f;
    int spawnFailures, spawned;
    boolean havePlayer;
    float lastPx, lastPz, playerSpeed;

    Sim(long seed) { rnd = new Random(seed); }

    float rf(float a, float b) { return a + rnd.nextFloat() * (b - a); }

    int totalAnimals() { int n = 0; for (Group g : groups) n += g.alive(); return n; }
    int animals(int species) { int n = 0; for (Group g : groups) if (g.sp.idx == species) n += g.alive(); return n; }
    int groupsOf(Species sp) { int n = 0; for (Group g : groups) if (g.sp == sp && g.alive() > 0) n++; return n; }

    void clear() { groups.clear(); }

    // ------------------------------------------------------------------ main step

    void update(Env e, Ear ear, float dt) {
        if (dt <= 0f) return;
        dt = Math.min(dt, 0.1f);
        float px = e.px(), pz = e.pz();
        if (havePlayer) {
            float d = (float) Math.hypot(px - lastPx, pz - lastPz);
            if (d > 200f) clear();                                   // teleport / new spawn point: start over
            playerSpeed = playerSpeed * 0.9f + 0.1f * Math.min(30f, d / dt);
        }
        lastPx = px; lastPz = pz; havePlayer = true;

        spawnT -= dt;
        if (spawnT <= 0f) { spawnT = rf(1.2f, 2.5f); trySpawn(e); }

        float day = e.daylight();
        for (int i = groups.size() - 1; i >= 0; i--) {
            Group g = groups.get(i);
            g.age += dt;
            float d2 = (g.cx - px) * (g.cx - px) + (g.cz - pz) * (g.cz - pz);
            float remove = removeDistance(g.sp);
            if (!g.sp.on || g.alive() == 0 || d2 > remove * remove) { groups.remove(i); continue; }
            if (!g.preview && !g.sp.timeOk(day) && g.leaveT < 0f) g.leaveT = 45f;
            if (g.preview && g.age > 90f && g.leaveT < 0f) g.leaveT = 30f;
            if (g.leaveT >= 0f) {
                g.leaveT -= dt;
                boolean seen = false;
                for (Animal a : g.members) if (!a.dead && visible(e, a) && a.dist2(px, pz) < 50f * 50f) seen = true;
                if (g.leaveT <= 0f || !seen) { groups.remove(i); continue; }
            }
            switch (g.sp.kind) {
                case Species.LAND: land(g, e, ear, dt); break;
                case Species.FLYER: fly(g, e, ear, dt); break;
                default: swim(g, e, ear, dt); break;
            }
            for (Animal a : g.members) {
                if (a.dead) continue;
                clamp(a, e);
                a.tick(dt);
                calls(a, e, ear, dt);
            }
            g.members.removeIf(a -> a.dead);
        }
    }

    static float removeDistance(Species sp) {
        return sp.kind == Species.FLYER ? Config.flyerRemove : sp.kind == Species.WATER ? Config.waterRemove : Config.removeDistance;
    }

    /** roughly in front of the camera (a 120 degree cone) */
    static boolean visible(Env e, Animal a) {
        float dx = a.x - e.px(), dz = a.z - e.pz(), cx = e.camX(), cz = e.camZ();
        float l = (float) Math.hypot(dx, dz), cl = (float) Math.hypot(cx, cz);
        if (l < 4f || cl < 1e-4f) return true;
        return (dx * cx + dz * cz) / (l * cl) > 0.5f;
    }

    void calls(Animal a, Env e, Ear ear, float dt) {
        if (a.sp.callEvery <= 0f || ear == null) return;
        a.callT -= dt;
        if (a.callT <= 0f) {
            a.callT = rf(a.sp.callEvery * 0.6f, a.sp.callEvery * 1.6f) * Config.callScale;
            if (a.dist2(e.px(), e.pz()) < a.sp.callRange * a.sp.callRange) ear.call(a);
        }
    }

    // ------------------------------------------------------------------ spawning

    void trySpawn(Env e) {
        int cap = Config.maxAnimals - totalAnimals();
        if (cap <= 0) return;
        float day = e.daylight();
        List<Species> want = new ArrayList<>();
        for (Species sp : Species.ALL)
            if (sp.on && sp.ready && sp.groups > 0 && sp.timeOk(day) && groupsOf(sp) < sp.groups) want.add(sp);
        if (want.isEmpty()) return;
        Species sp = want.get(rnd.nextInt(want.size()));
        float[] at = findSpot(e, sp, Config.spawnMin, Config.spawnMax, true, 24);
        if (at == null) { spawnFailures++; return; }
        int n = sp.sizeMin + rnd.nextInt(sp.sizeMax - sp.sizeMin + 1);
        makeGroup(e, sp, at, Math.min(n, cap), false);
    }

    /** a place for this species: ring around the player, preferring out of sight. null when none was found. */
    float[] findSpot(Env e, Species sp, float rMin, float rMax, boolean hidden, int tries) {
        float px = e.px(), pz = e.pz(), cx = e.camX(), cz = e.camZ();
        float view = (float) Math.atan2(cx, cz);
        for (int i = 0; i < tries; i++) {
            float ang = hidden && i < tries * 2 / 3 ? view + PI + rf(-1.6f, 1.6f) : rf(0f, TWO_PI);
            float r = rf(rMin, rMax);
            float x = px + (float) Math.sin(ang) * r, z = pz + (float) Math.cos(ang) * r;
            float y = spotOk(e, sp, x, z);
            if (!Float.isNaN(y)) return new float[]{x, y, z};
        }
        return null;
    }

    /** NaN when this species cannot be at x,z; else the height to put it at */
    static float spotOk(Env e, Species sp, float x, float z) {
        float g = e.ground(x, z, e.py() + 60f);
        if (Float.isNaN(g)) return Float.NaN;
        float w = e.water();
        if (sp.kind == Species.WATER) {
            if (w - g < sp.depth) return Float.NaN;
            for (int k = 0; k < 4; k++) {                           // open water around it, not a puddle
                float ax = x + (k == 0 ? 5f : k == 1 ? -5f : 0f), az = z + (k == 2 ? 5f : k == 3 ? -5f : 0f);
                float ga = e.ground(ax, az, e.py() + 60f);
                if (Float.isNaN(ga) || w - ga < sp.depth * 0.7f) return Float.NaN;
            }
            return (g + w) * 0.5f;
        }
        if (sp.kind == Species.FLYER && sp.time == Species.NIGHT) return Math.max(g, w) + sp.flyLo + 2f;
        if (g < w + 0.4f || e.lot(x, z)) return Float.NaN;
        for (int k = 0; k < 4; k++) {                               // not on a cliff edge
            float ax = x + (k == 0 ? 2f : k == 1 ? -2f : 0f), az = z + (k == 2 ? 2f : k == 3 ? -2f : 0f);
            float ga = e.ground(ax, az, g + 4f);
            if (Float.isNaN(ga) || Math.abs(ga - g) > 1.6f || ga < w + 0.2f) return Float.NaN;
        }
        return sp.kind == Species.FLYER ? g + rf0(sp.flyLo, sp.flyHi) : g;
    }

    private static float rf0(float a, float b) { return (a + b) * 0.5f; }

    Group makeGroup(Env e, Species sp, float[] at, int n, boolean preview) {
        Group g = new Group(sp);
        g.cx = at[0]; g.cy = at[1]; g.cz = at[2]; g.moveT = rf(15f, 35f); g.landT = rf(20f, 50f); g.preview = preview;
        for (int i = 0; i < n; i++) {
            Animal a = new Animal(sp, g);
            float r = sp.kind == Species.WATER ? (sp.idx == 9 ? 1.5f : 4f) : sp.kind == Species.FLYER ? 3f : 4f;
            float ang = rf(0f, TWO_PI), rr = i == 0 ? 0f : rf(0.8f, r);
            a.x = at[0] + (float) Math.sin(ang) * rr; a.z = at[2] + (float) Math.cos(ang) * rr; a.y = at[1];
            if (sp.kind != Species.WATER) {
                float y = spotOk(e, sp, a.x, a.z);
                if (Float.isNaN(y)) { a.x = at[0]; a.z = at[2]; a.y = at[1]; } else a.y = y;
            }
            a.heading = rf(0f, TWO_PI);
            look(a);
            a.offX = (float) Math.sin(ang) * rr; a.offZ = (float) Math.cos(ang) * rr; a.offY = rf(-0.6f, 0.6f);
            a.phase = rf(0f, TWO_PI);
            a.callT = rf(3f, Math.max(4f, sp.callEvery));
            a.flying = sp.kind == Species.FLYER;
            a.state = sp.kind == Species.FLYER ? Animal.FLY : sp.kind == Species.WATER ? Animal.SWIM : (rnd.nextBoolean() ? Animal.FEED : Animal.IDLE);
            a.stateT = rf(2f, 10f);
            a.tx = a.x; a.ty = a.y; a.tz = a.z;
            a.play(sp.kind == Species.FLYER ? sp.aRun : sp.kind == Species.WATER ? sp.aWalk : a.state == Animal.FEED ? sp.aFeed : sp.aIdle, 1f);
            a.clipT = rf(0f, Assets.duration(sp, a.clip));
            clamp(a, e);
            g.members.add(a);
        }
        groups.add(g);
        spawned += n;
        return g;
    }

    /** every animal its own size, a slight tint and its own voice */
    void look(Animal a) {
        if (!Config.individual) return;
        a.scale = rf(0.88f, 1.12f);
        float base = rf(-0.06f, 0.06f);
        a.tr = 1f + base + rf(-0.025f, 0.025f); a.tg = 1f + base + rf(-0.025f, 0.025f); a.tb = 1f + base + rf(-0.025f, 0.025f);
        a.voice = rf(0.9f, 1.12f) * (1f + (1f - a.scale) * 0.4f);
    }

    /** /wildlife spawn: a group in front of the player (water animals: the nearest deep enough water) */
    boolean spawnNear(Env e, Species sp) {
        int cap = Config.maxAnimals - totalAnimals();
        if (cap <= 0 || !sp.ready) return false;
        float px = e.px(), pz = e.pz(), cx = e.camX(), cz = e.camZ(), cl = (float) Math.hypot(cx, cz);
        if (cl < 1e-4f) { cx = 0f; cz = 1f; cl = 1f; }
        cx /= cl; cz /= cl;
        float[] at = null;
        for (int i = 0; i < 40 && at == null; i++) {
            float d = sp.kind == Species.WATER ? rf(8f, 60f) : rf(10f, 22f);
            float side = rf(-0.5f, 0.5f) * (sp.kind == Species.WATER ? 3f : 1f);
            float x = px + (cx * (float) Math.cos(side) - cz * (float) Math.sin(side)) * d;
            float z = pz + (cz * (float) Math.cos(side) + cx * (float) Math.sin(side)) * d;
            float y = spotOk(e, sp, x, z);
            if (!Float.isNaN(y)) at = new float[]{x, y, z};
        }
        if (at == null) at = findSpot(e, sp, 8f, 70f, false, 60);
        if (at == null) return false;
        int n = sp.sizeMin + rnd.nextInt(sp.sizeMax - sp.sizeMin + 1);
        makeGroup(e, sp, at, Math.min(n, cap), !sp.timeOk(e.daylight()));
        return true;
    }

    // ------------------------------------------------------------------ land animals

    void land(Group g, Env e, Ear ear, float dt) {
        Species sp = g.sp;
        float px = e.px(), pz = e.pz();
        // the herd drifts slowly
        g.moveT -= dt;
        if (g.moveT <= 0f) {
            g.moveT = rf(20f, 45f);
            for (int i = 0; i < 6; i++) {
                float ang = rf(0f, TWO_PI), r = rf(8f, 22f);
                float x = g.cx + (float) Math.sin(ang) * r, z = g.cz + (float) Math.cos(ang) * r;
                if (!Float.isNaN(spotOk(e, sp, x, z))) { g.cx = x; g.cz = z; break; }
            }
        }
        if (g.leaveT >= 0f && g.fleeT <= 0f) {                        // walk away from the player
            float ax = g.cx - px, az = g.cz - pz, l = Math.max(1f, (float) Math.hypot(ax, az));
            g.cx += ax / l * dt * sp.walk; g.cz += az / l * dt * sp.walk;
        }
        // flee
        boolean near = false;
        float shy = sp.shy * Config.shyScale * (playerSpeed > 6f ? 1.6f : 1f);
        if (shy > 0f) for (Animal a : g.members) if (!a.dead && a.dist2(px, pz) < shy * shy) near = true;
        if (near && g.fleeT <= 0f) {
            g.fleeT = rf(5f, 8f);
            float ax = g.cx - px, az = g.cz - pz, l = Math.max(1f, (float) Math.hypot(ax, az));
            g.cx += ax / l * 25f; g.cz += az / l * 25f;
            if (ear != null) for (Animal a : g.members) if (!a.dead) { ear.startle(a); break; }
            for (Animal a : g.members) { a.state = Animal.RUN; a.stateT = g.fleeT; }
        }
        if (g.fleeT > 0f) g.fleeT -= dt;

        for (Animal a : g.members) {
            if (a.dead) continue;
            a.stateT -= dt;
            if (a.state == Animal.RUN) {
                float ax = a.x - px, az = a.z - pz, l = Math.max(0.5f, (float) Math.hypot(ax, az));
                a.tx = a.x + ax / l * 10f + a.offX * 0.3f; a.tz = a.z + az / l * 10f + a.offZ * 0.3f;
                if (a.stateT <= 0f) { a.state = Animal.IDLE; a.stateT = rf(2f, 5f); }
            } else if (a.stateT <= 0f) {
                if (a.state == Animal.WALK || rnd.nextFloat() < 0.45f) {
                    a.state = rnd.nextFloat() < 0.6f ? Animal.FEED : Animal.IDLE; a.stateT = rf(4f, 14f);
                } else {
                    a.state = Animal.WALK; a.stateT = rf(6f, 15f);
                    float ang = rf(0f, TWO_PI), r = rf(0.5f, 6f) * Math.max(1f, Math.min(1.5f, g.members.size() / 3f));
                    a.tx = g.cx + (float) Math.sin(ang) * r; a.tz = g.cz + (float) Math.cos(ang) * r;
                }
            }
            float want = a.state == Animal.RUN ? sp.run : a.state == Animal.WALK ? sp.walk : 0f;
            if (a.state == Animal.WALK && a.dist2(a.tx, a.tz) < 0.6f) { a.state = Animal.IDLE; a.stateT = rf(3f, 10f); want = 0f; }
            if (want > 0f) {
                float th = (float) Math.atan2(a.tx - a.x, a.tz - a.z);
                a.heading = turn(a.heading, th, (a.state == Animal.RUN ? 2.6f : 1.4f) * dt);
            }
            a.speed += (want - a.speed) * Math.min(1f, dt * (a.state == Animal.RUN ? 3f : 2f));
            if (a.speed > 0.02f) step(a, e, dt);
            separate(a, g, dt);
            // animation from what it does
            if (a.speed > (sp.walk + sp.run) * 0.5f && sp.aRun != null) a.play(sp.aRun, clampRate(a.speed / (sp.runRef * a.scale)));
            else if (a.speed > 0.15f) a.play(sp.aWalk, clampRate(a.speed / (sp.walkRef * a.scale)));
            else a.play(a.state == Animal.FEED ? sp.aFeed : sp.aIdle, 1f);
        }
    }

    static float clampRate(float r) { return Math.max(0.45f, Math.min(1.9f, r)); }

    /** one step forward on the ground; turns back at water, building lots, steep steps and unknown ground */
    void step(Animal a, Env e, float dt) {
        float nx = a.x + (float) Math.sin(a.heading) * a.speed * dt, nz = a.z + (float) Math.cos(a.heading) * a.speed * dt;
        float probe = Math.max(0.8f, a.speed * 0.6f);
        float fx = a.x + (float) Math.sin(a.heading) * probe, fz = a.z + (float) Math.cos(a.heading) * probe;
        float gf = e.ground(fx, fz, a.y + 3f), gn = e.ground(nx, nz, a.y + 3f), w = e.water();
        boolean bad = Float.isNaN(gf) || Float.isNaN(gn) || gf < w + 0.25f || gn < w + 0.25f
                || Math.abs(gf - a.y) > 1.1f * Math.max(1f, probe) || e.lot(fx, fz);
        if (bad) {
            a.heading += PI * rf(0.6f, 1.4f) * (rnd.nextBoolean() ? 1f : -1f);
            a.speed *= 0.3f;
            a.tx = a.x + (float) Math.sin(a.heading) * 4f; a.tz = a.z + (float) Math.cos(a.heading) * 4f;
            if (a.state == Animal.WALK) { a.state = Animal.IDLE; a.stateT = rf(1f, 3f); }
            return;
        }
        a.x = nx; a.z = nz; a.y = gn;
        float L = Math.max(0.3f, Assets.length(a.sp) * a.scale * 0.45f);
        float gb = e.ground(a.x - (float) Math.sin(a.heading) * L, a.z - (float) Math.cos(a.heading) * L, a.y + 3f);
        float gF = e.ground(a.x + (float) Math.sin(a.heading) * L, a.z + (float) Math.cos(a.heading) * L, a.y + 3f);
        if (!Float.isNaN(gb) && !Float.isNaN(gF)) {
            float p = (float) Math.atan2(gb - gF, 2f * L);
            p = Math.max(-0.45f, Math.min(0.45f, p));
            a.pitch += (p - a.pitch) * Math.min(1f, dt * 4f);
        }
    }

    void separate(Animal a, Group g, float dt) {
        float min = Math.max(0.4f, Assets.length(a.sp) * a.scale * 0.8f);
        for (Animal b : g.members) {
            if (b == a || b.dead) continue;
            float dx = a.x - b.x, dz = a.z - b.z, d2 = dx * dx + dz * dz;
            if (d2 < min * min && d2 > 1e-6f) {
                float d = (float) Math.sqrt(d2), push = (min - d) * Math.min(1f, dt * 2f) * 0.5f;
                float nx = a.x + dx / d * push, nz = a.z + dz / d * push;
                if (a.sp.kind != Species.LAND) { a.x = nx; a.z = nz; }
                else { a.x = nx; a.z = nz; }
            }
        }
    }

    static float turn(float from, float to, float max) {
        float d = to - from;
        while (d > PI) d -= TWO_PI;
        while (d < -PI) d += TWO_PI;
        if (d > max) d = max; else if (d < -max) d = -max;
        return from + d;
    }

    static float angleDiff(float a, float b) {
        float d = b - a;
        while (d > PI) d -= TWO_PI;
        while (d < -PI) d += TWO_PI;
        return d;
    }

    // ------------------------------------------------------------------ fliers

    void fly(Group g, Env e, Ear ear, float dt) {
        Species sp = g.sp;
        float px = e.px(), pz = e.pz(), w = e.water();
        boolean bat = sp.time == Species.NIGHT;
        g.moveT -= dt;
        if (g.moveT <= 0f && !g.landing && !g.landed) {
            g.moveT = rf(15f, 35f);
            float ang = rf(0f, TWO_PI), r = rf(10f, 30f);
            g.cx += (float) Math.sin(ang) * r; g.cz += (float) Math.cos(ang) * r;
        }
        if (g.leaveT >= 0f) {                                       // fly off, away from the player
            float ax = g.cx - px, az = g.cz - pz, l = Math.max(1f, (float) Math.hypot(ax, az));
            g.cx += ax / l * dt * 8f; g.cz += az / l * dt * 8f; g.landing = false;
            if (g.landed) takeOff(g);
        }
        // crows land now and then on open dry ground near the centre, and take off when you come close
        if (!bat && sp.aFeed != null) {
            g.landT -= dt;
            if (!g.landing && !g.landed && g.landT <= 0f && g.leaveT < 0f) {
                float gy = spotOk(e, sp, g.cx, g.cz);
                float gr = e.ground(g.cx, g.cz, e.py() + 60f);
                if (!Float.isNaN(gy) && !Float.isNaN(gr) && gr > w + 0.4f && !e.lot(g.cx, g.cz)) {
                    g.landing = true; g.landT = rf(25f, 45f);
                    for (Animal a : g.members) {
                        float lx = g.cx + a.offX, lz = g.cz + a.offZ, ly = e.ground(lx, lz, e.py() + 60f);
                        if (Float.isNaN(ly) || ly < w + 0.3f || e.lot(lx, lz)) { lx = g.cx; lz = g.cz; ly = gr; }
                        a.tx = lx; a.tz = lz; a.ty = ly;
                    }
                } else g.landT = rf(8f, 15f);
            } else if (g.landed && (g.landT <= 0f || nearPlayer(g, px, pz, sp.shy * Config.shyScale))) {
                if (g.landT > 0f && ear != null) for (Animal a : g.members) if (!a.dead) { ear.startle(a); break; }
                takeOff(g);
            }
        }
        boolean allDown = g.landing;
        for (Animal a : g.members) {
            if (a.dead) continue;
            float surface = surface(e, a.x, a.z, a.y);
            if (!a.flying) {                                        // on the ground: peck, look around, hop a little
                a.stateT -= dt;
                if (a.stateT <= 0f) { a.state = a.state == Animal.FEED ? Animal.IDLE : Animal.FEED; a.stateT = rf(2f, 6f); }
                float gr = e.ground(a.x, a.z, a.y + 2f);
                if (!Float.isNaN(gr)) a.y = gr;
                a.speed = 0f; a.pitch *= 0.9f; a.roll *= 0.8f;
                a.play(a.state == Animal.FEED ? sp.aFeed : sp.aIdle, 1f);
                continue;
            }
            float ox, oy, oz;
            if (g.landing) {
                ox = a.tx; oz = a.tz; oy = a.ty;
            } else {
                a.phase += dt * (bat ? 1.4f : 0.45f) * (a.offX >= 0 ? 1f : -1f);
                float r = bat ? 5f + Math.abs(a.offX) : 8f + Math.abs(a.offX) * 2f;
                ox = g.cx + (float) Math.sin(a.phase) * r; oz = g.cz + (float) Math.cos(a.phase) * r;
                float base = surface(e, ox, oz, a.y);
                float alt = bat ? sp.flyLo + (sp.flyHi - sp.flyLo) * (0.5f + 0.5f * (float) Math.sin(a.phase * 2.3f + a.offY * 3f))
                        : sp.flyLo + (sp.flyHi - sp.flyLo) * (0.5f + 0.3f * a.offY);
                oy = (Float.isNaN(base) ? a.y : base) + alt;
                if (bat) { ox += (float) Math.sin(a.phase * 5.1f) * 1.5f; oy += (float) Math.sin(a.phase * 3.7f) * 0.8f; }
            }
            float th = (float) Math.atan2(ox - a.x, oz - a.z);
            float hd = (float) Math.hypot(ox - a.x, oz - a.z);
            float before = a.heading;
            a.heading = turn(a.heading, th, (bat ? 3.5f : 1.3f) * dt * (g.landing && hd < 6f ? 2.5f : 1f));
            float sp0 = g.landing ? Math.max(1.2f, Math.min(sp.run, hd * 0.8f)) : sp.run * (bat ? rf(0.85f, 1.1f) : 1f);
            a.speed += (sp0 - a.speed) * Math.min(1f, dt * 2f);
            a.x += (float) Math.sin(a.heading) * a.speed * dt; a.z += (float) Math.cos(a.heading) * a.speed * dt;
            float vy = Math.max(-3f, Math.min(3f, (oy - a.y) * 0.8f));
            a.y += vy * dt;
            float turnRate = angleDiff(before, a.heading) / dt;
            a.roll += (Math.max(-0.7f, Math.min(0.7f, -turnRate * 0.35f)) - a.roll) * Math.min(1f, dt * 3f);
            a.pitch += ((float) Math.atan2(-vy, Math.max(1f, a.speed)) - a.pitch) * Math.min(1f, dt * 3f);
            if (g.landing) {
                float ground = e.ground(a.x, a.z, a.y + 2f);
                if (hd < 0.9f && !Float.isNaN(ground) && a.y - ground < 0.7f && ground > w + 0.3f) {
                    a.flying = false; a.y = ground; a.state = Animal.FEED; a.stateT = rf(2f, 6f); a.pitch = 0f; a.roll = 0f;
                    a.play(sp.aIdle, 1f);
                } else allDown = false;
            }
            if (a.flying) a.play(sp.aRun, clampRate(a.speed / sp.runRef) * (vy > 0.5f ? 1.25f : 1f));
            if (Float.isNaN(surface)) continue;
        }
        if (g.landing && allDown) { g.landing = false; g.landed = true; }
    }

    static boolean nearPlayer(Group g, float px, float pz, float d) {
        if (d <= 0f) return false;
        for (Animal a : g.members) if (!a.dead && a.dist2(px, pz) < d * d) return true;
        return false;
    }

    void takeOff(Group g) {
        g.landed = false; g.landing = false; g.landT = rf(30f, 60f); g.moveT = rf(10f, 20f);
        for (Animal a : g.members) { if (!a.flying) { a.flying = true; a.y += 0.35f; a.speed = 2f; a.state = Animal.FLY; } }
    }

    /** the higher of ground and water at x,z */
    static float surface(Env e, float x, float z, float yFrom) {
        float g = e.ground(x, z, yFrom + 40f);
        float w = e.water();
        return Float.isNaN(g) ? Float.NaN : Math.max(g, w);
    }

    // ------------------------------------------------------------------ water animals

    void swim(Group g, Env e, Ear ear, float dt) {
        Species sp = g.sp;
        float px = e.px(), py = e.py(), pz = e.pz(), w = e.water();
        g.moveT -= dt;
        if (g.moveT <= 0f) {
            g.moveT = rf(12f, 30f);
            for (int i = 0; i < 8; i++) {
                float ang = rf(0f, TWO_PI), r = rf(6f, 20f);
                float x = g.cx + (float) Math.sin(ang) * r, z = g.cz + (float) Math.cos(ang) * r;
                if (!Float.isNaN(spotOk(e, sp, x, z))) { g.cx = x; g.cz = z; break; }
            }
        }
        boolean scare = sp.shy > 0f && py < w && nearPlayer(g, px, pz, sp.shy * Config.shyScale);
        if (scare && g.fleeT <= 0f) g.fleeT = rf(3f, 5f);
        if (g.fleeT > 0f) g.fleeT -= dt;
        boolean school = sp.idx == 9;
        for (Animal a : g.members) {
            if (a.dead) continue;
            a.phase += dt * 0.3f;
            float ox, oz;
            if (school) { ox = g.cx + a.offX + (float) Math.sin(a.phase) * 1.5f; oz = g.cz + a.offZ + (float) Math.cos(a.phase) * 1.5f; }
            else { float r = 6f + Math.abs(a.offX) * 2f; ox = g.cx + (float) Math.sin(a.phase) * r; oz = g.cz + (float) Math.cos(a.phase) * r; }
            if (g.fleeT > 0f) { float ax = a.x - px, az = a.z - pz, l = Math.max(0.5f, (float) Math.hypot(ax, az)); ox = a.x + ax / l * 6f; oz = a.z + az / l * 6f; }
            float th = (float) Math.atan2(ox - a.x, oz - a.z);
            float before = a.heading;
            a.heading = turn(a.heading, th, (school ? 2.2f : 0.8f) * dt);
            float want = g.fleeT > 0f ? sp.run : sp.walk * (0.8f + 0.2f * (float) Math.sin(a.phase * 1.7f));
            a.speed += (want - a.speed) * Math.min(1f, dt * 1.5f);
            float nx = a.x + (float) Math.sin(a.heading) * a.speed * dt, nz = a.z + (float) Math.cos(a.heading) * a.speed * dt;
            float probe = Math.max(1.5f, Assets.length(sp) * a.scale);
            float gf = e.ground(a.x + (float) Math.sin(a.heading) * probe, a.z + (float) Math.cos(a.heading) * probe, w + 2f);
            float gn = e.ground(nx, nz, w + 2f);
            float need = Math.max(sp.depth * 0.6f, (Assets.maxY(sp) - Assets.minY(sp)) * a.scale + 0.9f);
            if (Float.isNaN(gf) || Float.isNaN(gn) || w - gf < need || w - gn < need) {
                a.heading += PI * rf(0.5f, 1.0f) * (a.offX >= 0 ? 1f : -1f);   // shallow ahead: turn back to deep water
                a.speed *= 0.5f;
            } else { a.x = nx; a.z = nz; }
            // depth: middle of the water column, each fish at its own level
            float gr = e.ground(a.x, a.z, w + 2f);
            float lo = (Float.isNaN(gr) ? w - sp.depth : gr) + 0.3f - Assets.minY(sp) * a.scale;
            float hi = w - 0.3f - Assets.maxY(sp) * a.scale;
            float ty = Math.max(lo, Math.min(hi, (lo + hi) * 0.5f + a.offY * Math.max(0f, (hi - lo) * 0.35f)));
            float vy = Math.max(-0.8f, Math.min(0.8f, (ty - a.y) * 0.5f));
            a.y += vy * dt;
            float turnRate = angleDiff(before, a.heading) / dt;
            a.roll += (Math.max(-0.35f, Math.min(0.35f, -turnRate * 0.2f)) - a.roll) * Math.min(1f, dt * 2f);
            a.pitch += ((float) Math.atan2(-vy, Math.max(0.5f, a.speed)) - a.pitch) * Math.min(1f, dt * 2f);
            String clip = a.speed > (sp.walk + sp.run) * 0.5f ? sp.aRun : sp.aWalk;
            if (sp.idx == 11 && g.fleeT <= 0f) clip = Math.sin(a.phase * 0.7f) > 0.2f ? sp.aIdle : sp.aWalk;   // manta: glide, then a few beats
            a.play(clip, clampRate(a.speed / (clip.equals(sp.aRun) ? sp.runRef : sp.walkRef)));
        }
    }

    // ------------------------------------------------------------------ the hard rules

    /** Run after every step. Water animals: whole body below the surface (and above the bottom); if the water is too shallow
     *  for them they are removed. Fliers in the air: 0.3 m above ground and water. Land animals: on the ground. */
    static void clamp(Animal a, Env e) {
        Species sp = a.sp;
        float w = e.water();
        float g = e.ground(a.x, a.z, Math.max(a.y, w) + 3f);
        if (sp.kind == Species.WATER) {
            float top = w - 0.3f - Assets.maxY(sp) * a.scale;             // highest allowed origin height
            float bottom = (Float.isNaN(g) ? -Float.MAX_VALUE : g + 0.2f) - Assets.minY(sp) * a.scale;
            if (a.y > top) a.y = top;
            if (a.y < bottom) a.y = bottom;
            if (a.y > top || (!Float.isNaN(g) && g > w - 0.5f)) { a.y = Math.min(a.y, top); a.dead = true; }   // stranded: gone
        } else if (sp.kind == Species.FLYER && a.flying) {
            float s = Float.isNaN(g) ? w : Math.max(g, w);
            float low = s + 0.3f - Assets.minY(sp) * a.scale;
            if (a.y < low) a.y = low;
        } else if (!Float.isNaN(g) && (sp.kind == Species.LAND || !a.flying)) {
            if (Math.abs(a.y - g) < 2.5f) a.y = g;
        }
    }
}
