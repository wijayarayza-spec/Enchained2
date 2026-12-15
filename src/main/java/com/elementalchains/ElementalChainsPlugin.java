package com.elementalchains;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Elemental Chains - five elemental chains with custom 3D models and abilities. */
public final class ElementalChainsPlugin extends JavaPlugin {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private DataStore dataStore;
    private ChainManager chainManager;
    private Fx fx;
    private TargetUtil targetUtil;
    private BleedManager bleedManager;
    private FireCircleManager fireCircleManager;
    private StunManager stunManager;
    private SharkSummoner sharkSummoner;
    private DoubleJumpManager doubleJumpManager;
    private ActiveAbilities activeAbilities;
    private AmbientEffects ambientEffects;
    private ChainGui chainGui;
    private SoulGui soulGui;
    private CombatListener combatListener;
    private SpecialGui specialGui;
    private HudManager hudManager;
    private Tier2 tier2;
    private final java.util.Map<java.util.UUID, Long> actionBarBusyUntil = new java.util.HashMap<>();

    private BukkitTask ambientTask;
    private BukkitTask passiveTask;
    private BukkitTask autosaveTask;
    private BukkitTask hudTask;
    private BukkitTask tier2Task;
    private int configWarnings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();
        validateConfig();

        dataStore = new DataStore(this);
        dataStore.load();
        fx = new Fx(this);
        targetUtil = new TargetUtil(this);
        chainManager = new ChainManager(this);
        bleedManager = new BleedManager(this);
        fireCircleManager = new FireCircleManager(this);
        stunManager = new StunManager(this);
        sharkSummoner = new SharkSummoner(this);
        doubleJumpManager = new DoubleJumpManager(this);
        activeAbilities = new ActiveAbilities(this);
        ambientEffects = new AmbientEffects(this);
        chainGui = new ChainGui(this);
        soulGui = new SoulGui(this);
        specialGui = new SpecialGui(this);
        hudManager = new HudManager(this);
        tier2 = new Tier2(this);
        tier2.basalt.recover();
        combatListener = new CombatListener(this);

        Bukkit.getPluginManager().registerEvents(combatListener, this);
        Bukkit.getPluginManager().registerEvents(soulGui, this);
        Bukkit.getPluginManager().registerEvents(specialGui, this);
        Bukkit.getPluginManager().registerEvents(new Tier2Listener(this), this);
        Bukkit.getPluginManager().registerEvents(new SoulListener(this), this);
        Bukkit.getPluginManager().registerEvents(new AbilityListener(this), this);
        Bukkit.getPluginManager().registerEvents(new SessionListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ItemListener(this), this);
        Bukkit.getPluginManager().registerEvents(chainGui, this);

        PluginCommand cmd = getCommand("chains");
        if (cmd == null) {
            getLogger().severe("Command 'chains' missing from plugin.yml - the plugin is broken!");
        } else {
            ChainsCommand handler = new ChainsCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
            PluginCommand soul = getCommand("soul");
            if (soul == null) {
                getLogger().severe("Command 'soul' missing from plugin.yml!");
            } else {
                soul.setExecutor(handler);
            }
        }

        startTasks();
        for (Player p : Bukkit.getOnlinePlayers()) { // supports /reload
            chainManager.refresh(p);
        }
        getLogger().info("ElementalChains enabled. Resource pack: see README (item models "
                + "elementalchains:<element>_chain).");
    }

    @Override
    public void onDisable() {
        stopTasks();
        if (fireCircleManager != null) {
            fireCircleManager.clearAll();
        }
        if (sharkSummoner != null) {
            sharkSummoner.clearAll();
        }
        if (stunManager != null) {
            stunManager.clearAll();
        }
        if (specialGui != null) {
            specialGui.clearAll();
        }
        if (tier2 != null) {
            tier2.clearAll();
        }
        if (bleedManager != null) {
            bleedManager.clearAll();
        }
        if (chainManager != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                chainManager.onQuit(p);
            }
        }
        if (dataStore != null) {
            dataStore.save(false);
        }
    }

    // ------------------------------------------------------------------ tasks

    private void startTasks() {
        int ambient = Math.max(2, getConfig().getInt("particles.ambient-interval-ticks", 10));
        ambientTask = Bukkit.getScheduler().runTaskTimer(this, ambientEffects::tick, 20L, ambient);
        int passive = Math.max(10, getConfig().getInt("settings.passive-check-interval-ticks", 40));
        passiveTask = Bukkit.getScheduler().runTaskTimer(this, chainManager::maintainPassives, passive, passive);
        int hudTicks = Math.max(2, getConfig().getInt("hud.update-ticks", 4));
        hudTask = Bukkit.getScheduler().runTaskTimer(this, hudManager::tick, 20L, hudTicks);
        tier2Task = Bukkit.getScheduler().runTaskTimer(this, tier2.lastStand::tick, 20L, 5L);
        long autosave = Math.max(1, getConfig().getInt("settings.autosave-minutes", 5)) * 60L * 20L;
        autosaveTask = Bukkit.getScheduler().runTaskTimer(this, () -> dataStore.saveIfDirty(true), autosave, autosave);
    }

    private void stopTasks() {
        for (BukkitTask t : new BukkitTask[]{ambientTask, passiveTask, autosaveTask, hudTask, tier2Task}) {
            if (t != null) {
                t.cancel();
            }
        }
        ambientTask = null;
        passiveTask = null;
        autosaveTask = null;
        hudTask = null;
        tier2Task = null;
    }

    /** Reloads config.yml and restarts the scheduled tasks. Returns the number of config warnings. */
    public int reloadAll() {
        reloadConfig();
        validateConfig();
        stopTasks();
        startTasks();
        for (Player p : Bukkit.getOnlinePlayers()) {
            chainManager.refresh(p);
        }
        return configWarnings;
    }

    private void warn(String message) {
        configWarnings++;
        getLogger().warning("Config: " + message);
    }

    private void validateConfig() {
        configWarnings = 0;
        String base = getConfig().getString("settings.base-material", "LEAD");
        Material m = Material.matchMaterial(base);
        if (m == null || m.isAir() || !m.isItem() || ChainManager.isVanillaChain(m)) {
            warn("settings.base-material '" + base + "' is not a usable item - falling back to LEAD.");
            getConfig().set("settings.base-material", "LEAD");
        }
        String[] nonNegative = {
                "chains.lightning.streak.damage", "chains.lightning.bolt.damage", "chains.lightning.bolt.cooldown-seconds",
                "chains.lightning.bolt.paralyze-seconds", "chains.lightning.bolt.max-range",
                "chains.fire.circle.cooldown-seconds", "chains.fire.circle.duration-seconds", "chains.fire.circle.radius",
                "chains.fire.circle.heal-amount", "chains.fire.circle.core.health",
                "chains.water.shark.cooldown-seconds", "chains.water.shark.damage", "chains.water.bleeding.duration-seconds",
                "chains.water.bleeding.total-damage", "chains.air.burst.cooldown-seconds", "chains.air.burst.radius",
                "chains.earth.tremor.cooldown-seconds", "chains.earth.tremor.radius", "chains.earth.tremor.stun-seconds",
                "chains.lightning.tier2.dash.cooldown-seconds", "chains.lightning.tier2.dash.distance",
                "chains.water.tier2.bite.cooldown-seconds", "chains.water.tier2.bite.damage", "chains.water.tier2.bite.heal",
                "chains.fire.tier2.fireball.cooldown-seconds", "chains.fire.tier2.fireball.damage",
                "chains.air.tier2.nimbus.cooldown-seconds", "chains.earth.tier2.drill.cooldown-seconds",
                "chains.earth.tier2.drill.damage-per-second", "chains.earth.tier2.last-stand-hp"};
        for (String k : nonNegative) {
            if (getConfig().getDouble(k, 0) < 0) {
                warn(k + " is negative and will be treated as 0.");
            }
        }
        if (getConfig().getInt("chains.lightning.streak.hits-required", 5) < 1) {
            warn("chains.lightning.streak.hits-required must be at least 1.");
        }
        if (getConfig().getBoolean("resource-pack.enabled", false)
                && getConfig().getString("resource-pack.url", "").isBlank()) {
            warn("resource-pack.enabled is true but resource-pack.url is empty - the pack will not be sent.");
        }
    }

    // ----------------------------------------------------------------- helpers

    /** Non-negative double from the config. */
    public double num(String path, double def) {
        return Math.max(0.0, getConfig().getDouble(path, def));
    }

    public double chance(String path) {
        return Math.max(0.0, Math.min(100.0, getConfig().getDouble(path, 5.0)));
    }

    public Component mm(String miniMessage) {
        return MM.deserialize(miniMessage);
    }

    private String raw(String key, String... kv) {
        String s = getConfig().getString("messages." + key, "<red>Missing message: " + key);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        }
        return s;
    }

    /** Message with the chat prefix. kv = placeholder, value, placeholder, value... */
    public Component msg(String key, String... kv) {
        return mm(getConfig().getString("messages.prefix", "") + raw(key, kv));
    }

    public void send(CommandSender to, String key, String... kv) {
        to.sendMessage(msg(key, kv));
    }

    public void actionBar(Player p, String key, String... kv) {
        p.sendActionBar(mm(raw(key, kv)));
        actionBarBusyUntil.put(p.getUniqueId(), System.currentTimeMillis() + 2200L); // HUD pauses so the message is readable
    }

    /** True while a plugin message is showing in the action bar (the HUD waits). */
    public boolean actionBarBusy(java.util.UUID id) {
        Long t = actionBarBusyUntil.get(id);
        return t != null && System.currentTimeMillis() < t;
    }

    public void debug(String s) {
        if (getConfig().getBoolean("settings.debug", false)) {
            getLogger().info("[debug] " + s);
        }
    }

    public DataStore data() {
        return dataStore;
    }

    public ChainManager chains() {
        return chainManager;
    }

    public Fx fx() {
        return fx;
    }

    public TargetUtil targets() {
        return targetUtil;
    }

    public BleedManager bleed() {
        return bleedManager;
    }

    public FireCircleManager fireCircles() {
        return fireCircleManager;
    }

    public StunManager stun() {
        return stunManager;
    }

    public SharkSummoner sharks() {
        return sharkSummoner;
    }

    public DoubleJumpManager doubleJump() {
        return doubleJumpManager;
    }

    public ActiveAbilities abilities() {
        return activeAbilities;
    }

    public ChainGui gui() {
        return chainGui;
    }

    public SoulGui soul() {
        return soulGui;
    }

    public SpecialGui specials() {
        return specialGui;
    }

    public HudManager hud() {
        return hudManager;
    }

    public Tier2 tier2() {
        return tier2;
    }

    public CombatListener combat() {
        return combatListener;
    }
}
