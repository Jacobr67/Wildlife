package wildlife;

/** One live animal: where it is, what it does, its own look and voice, and its animation clock. Nothing is saved. */
final class Animal {
    static final int IDLE = 0, FEED = 1, WALK = 2, RUN = 3, FLY = 4, SWIM = 5;

    final Species sp;
    final Group g;
    float x, y, z, heading, pitch, roll, speed;
    float tx, ty, tz;
    int state; float stateT;
    boolean flying, dead;
    /** individual look: size, slight tint (around 1.0), voice pitch; orbit/offset for flocks and shoals */
    float scale = 1f, tr = 1f, tg = 1f, tb = 1f, voice = 1f, phase, offX, offZ, offY;
    float callT;

    // animation: current clip and the one it is fading from
    String clip, prevClip; float clipT, prevT, fade = 1f, rate = 1f;
    final Model.Pose[] poses = new Model.Pose[3];
    /** set by the renderer: drawn this frame (for tests and status) */
    int lastLod = -1;

    Animal(Species sp, Group g) { this.sp = sp; this.g = g; }

    /** switch clip with a short cross-fade (0.3 s); rate = playback speed */
    void play(String name, float rate) {
        this.rate = rate;
        if (name == null || name.equals(clip)) return;
        prevClip = clip; prevT = clipT; clip = name; clipT = 0f; fade = prevClip == null ? 1f : 0f;
    }

    void tick(float dt) {
        float d = Assets.duration(sp, clip);
        clipT += dt * rate; if (d > 0f) clipT %= d;
        if (prevClip != null) {
            float pd = Assets.duration(sp, prevClip);
            prevT += dt * rate; if (pd > 0f) prevT %= pd;
        }
        if (fade < 1f) { fade = Math.min(1f, fade + dt / 0.3f); if (fade >= 1f) prevClip = null; }
    }

    float dist2(float px, float pz) { float dx = x - px, dz = z - pz; return dx * dx + dz * dz; }
}
