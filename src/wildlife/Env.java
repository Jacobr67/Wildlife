package wildlife;

/** What the animal logic needs to know about the world. The game implementation is GameBridge.GameEnv; tests use a fake. */
interface Env {
    /** top surface (terrain or blocks) at x,z searching down from yFrom; NaN when unknown (area not loaded) */
    float ground(float x, float z, float yFrom);
    /** visible water surface height */
    float water();
    /** true on a building lot (the player's base): animals keep off it */
    boolean lot(float x, float z);
    /** 1 = full day, 0 = night */
    float daylight();
    float px();
    float py();
    float pz();
    /** horizontal view direction (need not be normalised) */
    float camX();
    float camZ();
}
