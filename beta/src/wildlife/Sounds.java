package wildlife;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import edenmod.api.ModApi;

import java.io.File;

/**
 * Quiet animal sounds from the mod folder (sounds/*.ogg: cow and piglet cut from CC0 recordings, the rest synthesized;
 * see CREDITS-LICENSE.txt). Played with libGDX directly: volume falls off with distance, the pan follows the camera,
 * every animal has its own voice pitch. Follows the game's own sound switch and volume. Fish, sharks and rays are silent.
 */
final class Sounds {
    private Sounds() {}

    private static final java.util.Map<String, Sound> SOUNDS = new java.util.HashMap<>();
    private static int played;

    private static Sound sound(String name) {
        if (SOUNDS.containsKey(name)) return SOUNDS.get(name);
        Sound s = null;
        try {
            File dir = ModApi.modFolder(WildlifeMod.ID);
            File f = dir == null ? null : new File(dir, "sounds/" + name + ".ogg");
            if (f != null && f.isFile() && Gdx.audio != null) s = Gdx.audio.newSound(Gdx.files.absolute(f.getAbsolutePath()));
            else ModApi.warn(WildlifeMod.ID, "sound " + name + " not found (" + f + ")");
        } catch (Throwable t) {
            ModApi.warn(WildlifeMod.ID, "could not load sound " + name + ": " + t);
        }
        SOUNDS.put(name, s);
        return s;
    }

    static String status() {
        int n = 0;
        for (Sound s : SOUNDS.values()) if (s != null) n++;
        return n + " sounds loaded, " + played + " played";
    }

    static float[] spatial(Animal a, float base, float range) {
        float[] h = GameBridge.playerHead();
        if (h == null || range <= 0f) return null;
        float dx = a.x - h[0], dy = a.y - h[1], dz = a.z - h[2];
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float fall = Math.max(0f, 1f - d / range);
        float vol = base * Config.volume * GameBridge.soundVolume() * fall * fall;
        if (vol < 0.005f) return null;
        float pan = 0f;
        float[] dir = GameBridge.cameraDir();
        if (dir != null && d > 0.5f) {
            float rx = -dir[2], rz = dir[0], rl = (float) Math.hypot(rx, rz);
            if (rl > 1e-4f) pan = Math.max(-0.8f, Math.min(0.8f, (dx * rx + dz * rz) / (rl * Math.max(0.5f, (float) Math.hypot(dx, dz)))));
        }
        return new float[]{Math.min(1f, vol), pan};
    }

    private static void play(String name, Animal a, float base, float range) {
        if (!Config.sounds || !GameBridge.soundOn()) return;
        float[] sp = spatial(a, base, range);
        if (sp == null) return;
        Sound s = sound(name);
        if (s == null) return;
        try { s.play(sp[0], Math.max(0.6f, Math.min(1.6f, a.voice)), sp[1]); played++; } catch (Throwable ignored) {}
    }

    private static String pick(String[] names) { return names[names.length == 1 ? 0 : (int) (Math.random() * names.length)]; }

    static final Sim.Ear EAR = new Sim.Ear() {
        public void call(Animal a) { if (a.sp.idle.length > 0) play(pick(a.sp.idle), a, a.sp.callVol, a.sp.callRange); }
        public void startle(Animal a) { if (a.sp.alarm.length > 0) play(pick(a.sp.alarm), a, Math.min(1f, a.sp.callVol * 1.1f), a.sp.callRange); }
    };
}
