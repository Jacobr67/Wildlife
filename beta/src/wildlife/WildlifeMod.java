package wildlife;

import com.badlogic.gdx.Gdx;
import edenmod.api.EdenMod;
import edenmod.api.ModApi;

import java.io.File;

/**
 * Wildlife 2.0: real animals (foxes, roe deer, hares, crows, reindeer, pigs, cows, moose, bats, reef fish, reef sharks and
 * manta rays) from CC0 models, drawn by the mod itself in the game's deferred geometry pass (loader API 5, onGBufferPass)
 * and moved by Sim. Peaceful, singleplayer, nothing saved: animals appear out of sight and are removed again when far away.
 */
public final class WildlifeMod implements EdenMod {
    public static final String ID = "wildlife";
    static final String MIN_LOADER = "0.9.5";

    static final Sim SIM = new Sim(System.nanoTime());
    static final Env ENV = new GameBridge.GameEnv();
    private static Object lastWorld;
    private static boolean legacyChecked, warnedHook, started;
    private static int errors, drawErrors;

    public WildlifeMod() { ModApi.log(ID, "Wildlife 2.0.0 loaded (loader " + ModApi.loaderVersion() + ")"); }

    private static void start() {
        if (started) return;
        started = true;
        Config.load();
        File dir = ModApi.modFolder(ID);
        if (dir == null) { ModApi.warn(ID, "mod folder not found: no animals"); return; }
        Assets.startLoading(dir);
        ModApi.log(ID, Species.ALL.length + " species, at most " + Config.maxAnimals + " animals at once, sound volume " + Config.volume
                + ", textures up to " + Config.textureSize + " px");
        if (versionNumber(ModApi.loaderVersion()) < versionNumber(MIN_LOADER))
            ModApi.warn(ID, "needs Eden Mod Loader " + MIN_LOADER + " or newer (this is " + ModApi.loaderVersion() + "): animals stay off");
    }

    @Override
    public void onDescriptorsLoaded() { start(); }

    /** true when animals can be drawn: the loader has the G-buffer hook */
    static boolean canDraw() {
        try { return ModApi.hookReady("gbufferPass"); } catch (Throwable t) { return false; }
    }

    @Override
    public void onFrame() {
        try {
            start();
            if (!Assets.PENDING.isEmpty()) Renderer.uploadSome(2);
            Object w = GameBridge.world();
            if (w != lastWorld) { SIM.clear(); SIM.havePlayer = false; lastWorld = w; legacyChecked = false; }
            if (!GameBridge.inWorld()) return;
            if (!legacyChecked) {
                legacyChecked = true;
                int n = GameBridge.removeLegacy();
                if (n > 0) ModApi.log(ID, "removed " + n + " animals left over from Wildlife 1.x");
            }
            boolean on = ModApi.isOn(ID) && GameBridge.animalWorld() && canDraw();
            if (!canDraw() && !warnedHook) { warnedHook = true; ModApi.warn(ID, "loader hook 'gbufferPass' missing (needs Eden Mod Loader " + MIN_LOADER + "+): animals stay off"); }
            if (!on) { if (!SIM.groups.isEmpty()) SIM.clear(); return; }
            float dt = Gdx.graphics == null ? 0.016f : Gdx.graphics.getDeltaTime();
            SIM.update(ENV, Sounds.EAR, dt);
        } catch (Throwable t) { if (errors++ < 10) ModApi.error(ID, "frame", t); }
    }

    @Override
    public void onGBufferPass() {
        if (SIM.groups.isEmpty()) return;
        try {
            Renderer.draw(SIM.groups, GameBridge.renderCamera(), GameBridge.origin(), GameBridge.normalRot());
        } catch (Throwable t) {
            if (drawErrors++ < 5) ModApi.error(ID, "draw", t);
            if (drawErrors >= 5) { SIM.clear(); ModApi.warn(ID, "drawing failed 5 times: animals removed for this session"); }
        }
    }

    @Override
    public boolean onChatCommand(String cmd) {
        String c = cmd.trim().toLowerCase(java.util.Locale.ROOT);
        if (!c.equals("wildlife") && !c.startsWith("wildlife ")) return false;
        String arg = c.length() > 8 ? c.substring(8).trim() : "";
        try {
            if (arg.equals("reload")) {
                Config.load();
                GameBridge.say("Wildlife: settings reloaded from " + Config.file() + " (texture size changes need a restart)");
            } else if (arg.equals("clear")) {
                SIM.clear();
                GameBridge.say("Wildlife: all animals removed; new ones appear over time");
            } else if (arg.equals("list")) {
                StringBuilder sb = new StringBuilder("Wildlife species:");
                for (Species sp : Species.ALL) sb.append(' ').append(sp.key).append(sp.ready ? "" : sp.problem != null ? "(missing)" : "(loading)").append(',');
                GameBridge.say(sb.substring(0, sb.length() - 1) + ". /wildlife spawn <name>");
            } else if (arg.startsWith("spawn")) {
                Species sp = Species.find(arg.substring(5));
                if (!ModApi.isOn(ID) || !GameBridge.inWorld() || !GameBridge.animalWorld() || !canDraw()) GameBridge.say("Wildlife: switched off or not in a saved world");
                else if (sp == null) GameBridge.say("Wildlife: unknown animal '" + arg.substring(5).trim() + "'. /wildlife list shows the names");
                else if (!sp.ready) GameBridge.say("Wildlife: " + sp.name + (sp.problem != null ? " is missing from this install" : " is still loading"));
                else if (SIM.spawnNear(ENV, sp)) GameBridge.say("Wildlife: " + sp.name + (sp.timeOk(ENV.daylight()) ? "" : " (outside their time of day: they leave after a while)")
                        + (sp.kind == Species.WATER ? " in the nearest deep water" : " in front of you"));
                else GameBridge.say("Wildlife: no good spot nearby for " + sp.name + (sp.kind == Species.WATER ? " (needs water at least " + sp.depth + " m deep)" : sp.kind == Species.LAND ? " (dry open ground off building lots)" : "") + ", or the animal limit is reached");
            } else {
                StringBuilder sb = new StringBuilder("Wildlife 2.0.0 " + (ModApi.isOn(ID) ? "on" : "off") + ": " + SIM.totalAnimals() + "/" + Config.maxAnimals
                        + " animals (" + (ENV.daylight() < Sim.NIGHT ? "night" : "day") + ")");
                String sep = ": ";
                for (Species sp : Species.ALL) { int n = SIM.animals(sp.idx); if (n > 0) { sb.append(sep).append(n).append(' ').append(sp.name); sep = ", "; } }
                sb.append(". ").append(Assets.loadedSpecies).append('/').append(Species.ALL.length).append(" species loaded, ")
                  .append(Renderer.drawn).append(" drawn (").append(Renderer.lastNanos / 100_000 / 10f).append(" ms), ").append(Sounds.status())
                  .append(". /wildlife spawn <name>, list, clear, reload");
                GameBridge.say(sb.toString());
                if (!canDraw()) GameBridge.say("Wildlife: loader hook 'gbufferPass' missing: needs Eden Mod Loader " + MIN_LOADER + " or newer");
            }
        } catch (Throwable t) { GameBridge.say("Wildlife: " + t); }
        return true;
    }

    static int versionNumber(String v) {
        try {
            String[] p = v.split("\\.");
            int n = 0;
            for (int i = 0; i < 3; i++) n = n * 100 + (i < p.length ? Integer.parseInt(p[i].replaceAll("\\D.*", "")) : 0);
            return n;
        } catch (Exception e) { return 0; }
    }
}
