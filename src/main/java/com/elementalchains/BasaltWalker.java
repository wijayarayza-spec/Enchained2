package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityBlockFormEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tier II Fire passive "Basalt Walker" (like Frost Walker, for lava).
 * Lava under/around the walker becomes Basalt and is restored after a delay. Only LAVA is ever replaced
 * (never player-placed or protected blocks); the change goes through EntityBlockFormEvent so protection
 * plugins can veto it, and the original lava is persisted in basalt.yml so it can never be lost.
 */
public final class BasaltWalker {
    private static final class Tile {
        final UUID owner;
        final String world;
        final int x;
        final int y;
        final int z;
        final String original;
        long expireMs;

        Tile(UUID owner, String world, int x, int y, int z, String original, long expireMs) {
            this.owner = owner;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.original = original;
            this.expireMs = expireMs;
        }
    }

    private final ElementalChainsPlugin plugin;
    private final Map<String, Tile> tiles = new HashMap<>();
    private final File file;
    private BukkitTask task;
    private boolean dirty;
    private int runs;

    public BasaltWalker(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "basalt.yml");
    }

    private static String key(String world, int x, int y, int z) {
        return world + ";" + x + ";" + y + ";" + z;
    }

    /** Called when a Tier II Fire player changes block. */
    public void onMove(Player p, Location to) {
        World w = to.getWorld();
        if (w == null) {
            return;
        }
        int r = Math.max(1, plugin.getConfig().getInt("chains.fire.tier2.basalt-walker.radius", 2));
        long keepMs = (long) (plugin.num("chains.fire.tier2.basalt-walker.restore-seconds", 4.0) * 1000);
        int maxTiles = Math.max(10, plugin.getConfig().getInt("chains.fire.tier2.basalt-walker.max-tiles-per-player", 300));
        int cx = to.getBlockX();
        int cz = to.getBlockZ();
        int y = (int) Math.floor(to.getY()) - 1; // the layer directly beneath the walker's feet
        long now = System.currentTimeMillis();
        int owned = 0;
        for (Tile t : tiles.values()) {
            if (t.owner.equals(p.getUniqueId())) {
                owned++;
            }
        }
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r + 1) {
                    continue;
                }
                Block b = w.getBlockAt(cx + dx, y, cz + dz);
                String k = key(w.getName(), b.getX(), b.getY(), b.getZ());
                Tile existing = tiles.get(k);
                if (existing != null) {
                    if (existing.owner.equals(p.getUniqueId()) && b.getType() == Material.BASALT) {
                        existing.expireMs = now + keepMs; // still walking here: keep the path
                    }
                    continue;
                }
                if (b.getType() != Material.LAVA || owned >= maxTiles) {
                    continue;
                }
                if (b.getRelative(0, 1, 0).getType().isSolid()) {
                    continue; // don't entomb anything
                }
                BlockData original = b.getBlockData();
                BlockState ns = b.getState();
                ns.setType(Material.BASALT);
                EntityBlockFormEvent ev = new EntityBlockFormEvent(p, b, ns);
                Bukkit.getPluginManager().callEvent(ev); // protection plugins may cancel
                if (ev.isCancelled()) {
                    continue;
                }
                ns.update(true, false);
                tiles.put(k, new Tile(p.getUniqueId(), w.getName(), b.getX(), b.getY(), b.getZ(),
                        original.getAsString(), now + keepMs));
                owned++;
                dirty = true;
                Location c = b.getLocation().add(0.5, 1.05, 0.5);
                plugin.fx().particle(Particle.LAVA, c, 1, 0.3, 0.05, 0.3, 0.0);
                plugin.fx().particle(Particle.SMOKE, c, 3, 0.25, 0.05, 0.25, 0.01);
            }
        }
        if (!tiles.isEmpty() && task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
        }
    }

    private void tick() {
        runs++;
        long now = System.currentTimeMillis();
        Iterator<Tile> it = tiles.values().iterator();
        while (it.hasNext()) {
            Tile t = it.next();
            if (now < t.expireMs) {
                continue;
            }
            World w = Bukkit.getWorld(t.world);
            if (w == null) {
                continue;
            }
            if (!w.isChunkLoaded(t.x >> 4, t.z >> 4)) {
                continue; // restored as soon as the chunk is loaded again
            }
            Block b = w.getBlockAt(t.x, t.y, t.z);
            if (b.getType() != Material.BASALT) {
                it.remove(); // someone changed it - nothing of ours left to restore
                dirty = true;
                continue;
            }
            Player owner = Bukkit.getPlayer(t.owner);
            if (owner != null && owner.isOnline() && owner.getWorld().equals(w)
                    && plugin.chains().isTier2(owner, ChainType.FIRE)) {
                Location ol = owner.getLocation();
                double dx = ol.getX() - (t.x + 0.5);
                double dz = ol.getZ() - (t.z + 0.5);
                if (dx * dx + dz * dz < 2.5 && ol.getY() >= t.y && ol.getY() < t.y + 3.0) {
                    t.expireMs = now + 1000; // never drop a player into lava they are standing above
                    continue;
                }
            }
            b.setBlockData(Bukkit.createBlockData(t.original), true);
            plugin.fx().particle(Particle.LAVA, b.getLocation().add(0.5, 1.0, 0.5), 1, 0.2, 0.05, 0.2, 0.0);
            it.remove();
            dirty = true;
        }
        if (dirty && runs % 10 == 0) {
            save();
        }
        if (tiles.isEmpty() && task != null) {
            if (dirty) {
                save();
            }
            task.cancel();
            task = null;
        }
    }

    /** Restores every tile of one owner right now (unbind / quit / death). */
    public void restoreOwner(UUID owner) {
        List<String> remove = new ArrayList<>();
        for (Map.Entry<String, Tile> e : tiles.entrySet()) {
            if (e.getValue().owner.equals(owner)) {
                restore(e.getValue());
                remove.add(e.getKey());
            }
        }
        for (String k : remove) {
            tiles.remove(k);
        }
        if (!remove.isEmpty()) {
            dirty = true;
        }
    }

    private void restore(Tile t) {
        World w = Bukkit.getWorld(t.world);
        if (w == null) {
            return;
        }
        Block b = w.getBlockAt(t.x, t.y, t.z); // loads the chunk if needed
        if (b.getType() == Material.BASALT) {
            b.setBlockData(Bukkit.createBlockData(t.original), true);
        }
    }

    /** Server shutdown / reload: put all the lava back. */
    public void restoreAll() {
        for (Tile t : tiles.values()) {
            restore(t);
        }
        tiles.clear();
        dirty = true;
        save();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        int i = 0;
        for (Tile t : tiles.values()) {
            String b = "tiles." + (i++);
            y.set(b + ".owner", t.owner.toString());
            y.set(b + ".world", t.world);
            y.set(b + ".x", t.x);
            y.set(b + ".y", t.y);
            y.set(b + ".z", t.z);
            y.set(b + ".data", t.original);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save basalt.yml: " + ex.getMessage());
        }
    }

    /** After a crash: restore any lava that was still replaced when the server stopped. */
    public void recover() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("tiles");
        if (s == null) {
            return;
        }
        int n = 0;
        for (String k : s.getKeys(false)) {
            ConfigurationSection t = s.getConfigurationSection(k);
            if (t == null) {
                continue;
            }
            World w = Bukkit.getWorld(t.getString("world", ""));
            if (w == null) {
                continue;
            }
            try {
                Block b = w.getBlockAt(t.getInt("x"), t.getInt("y"), t.getInt("z"));
                if (b.getType() == Material.BASALT) {
                    b.setBlockData(Bukkit.createBlockData(t.getString("data", "minecraft:lava")), true);
                    n++;
                }
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("basalt.yml: bad block data in entry " + k);
            }
        }
        file.delete();
        if (n > 0) {
            plugin.getLogger().info("Restored " + n + " lava block(s) left over from Basalt Walker.");
        }
    }
}
