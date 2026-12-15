package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Loads and saves player chain data to plugins/ElementalChains/data.yml. */
public final class DataStore {
    private final ElementalChainsPlugin plugin;
    private final File file;
    private final Map<UUID, PlayerData> map = new HashMap<>();
    private final Set<UUID> usedRemovers = new HashSet<>();
    private boolean dirty;
    private final Object writeLock = new Object();

    public DataStore(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        map.clear();
        usedRemovers.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String r : yaml.getStringList("used-removers")) {
            try {
                usedRemovers.add(UUID.fromString(r));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("data.yml: skipping invalid remover id '" + r + "'");
            }
        }
        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players == null) {
            return;
        }
        int loaded = 0;
        for (String key : players.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("data.yml: skipping invalid UUID '" + key + "'");
                continue;
            }
            ConfigurationSection s = players.getConfigurationSection(key);
            if (s == null) {
                continue;
            }
            PlayerData d = new PlayerData(id);
            for (String o : s.getStringList("owned")) {
                ChainType t = ChainType.fromString(o);
                if (t == null) {
                    plugin.getLogger().warning("data.yml: unknown chain '" + o + "' for " + key + " (ignored)");
                } else {
                    d.owned.add(t);
                }
            }
            d.equipped = ChainType.fromString(s.getString("equipped"));
            d.tier = Math.max(1, Math.min(2, s.getInt("tier", 1)));
            d.boundAt = s.getLong("bound-at", 0L);
            d.hudEnabled = s.getBoolean("hud", true);
            ConfigurationSection cd = s.getConfigurationSection("cooldowns");
            if (cd != null) {
                long now = System.currentTimeMillis();
                for (String ability : cd.getKeys(false)) {
                    long end = cd.getLong(ability);
                    if (end > now) {
                        d.cooldowns.put(ability, end);
                    }
                }
            }
            map.put(id, d);
            loaded++;
        }
        plugin.getLogger().info("Loaded chain data for " + loaded + " player(s).");
    }

    /** Returns the player's data, creating an empty record if needed. */
    public PlayerData get(UUID uuid) {
        return map.computeIfAbsent(uuid, PlayerData::new);
    }

    /** Returns the data if it exists (never creates). Cheap - safe in hot paths. */
    public PlayerData peek(UUID uuid) {
        return map.get(uuid);
    }

    public boolean isRemoverUsed(UUID id) {
        return usedRemovers.contains(id);
    }

    /** Marks a Chain Remove item id as consumed (saved right away so duplicates can never be reused). */
    public void markRemoverUsed(UUID id) {
        usedRemovers.add(id);
        save(true);
    }

    public void markDirty() {
        dirty = true;
    }

    public void saveIfDirty(boolean async) {
        if (dirty) {
            save(async);
        }
    }

    public void save(boolean async) {
        dirty = false;
        final String content = serialize();
        if (async && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(content));
        } else {
            write(content);
        }
    }

    private String serialize() {
        YamlConfiguration yaml = new YamlConfiguration();
        long now = System.currentTimeMillis();
        yaml.set("used-removers", usedRemovers.stream().map(UUID::toString).toList());
        for (PlayerData d : map.values()) {
            d.cooldowns.values().removeIf(end -> end <= now);
            if (d.owned.isEmpty() && d.equipped == null && d.cooldowns.isEmpty() && d.hudEnabled) {
                continue;
            }
            String base = "players." + d.uuid;
            yaml.set(base + ".owned", d.owned.stream().map(ChainType::id).toList());
            yaml.set(base + ".equipped", d.equipped == null ? null : d.equipped.id());
            if (d.equipped != null) {
                yaml.set(base + ".tier", d.tier);
                yaml.set(base + ".bound-at", d.boundAt);
            }
            if (!d.hudEnabled) {
                yaml.set(base + ".hud", false);
            }
            for (Map.Entry<String, Long> e : d.cooldowns.entrySet()) {
                yaml.set(base + ".cooldowns." + e.getKey(), e.getValue());
            }
        }
        return yaml.saveToString();
    }

    private void write(String content) {
        synchronized (writeLock) {
            try {
                File dir = file.getParentFile();
                if (!dir.exists() && !dir.mkdirs()) {
                    plugin.getLogger().severe("Could not create plugin data folder: " + dir);
                    return;
                }
                File tmp = new File(dir, "data.yml.tmp");
                Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                plugin.getLogger().severe("Failed to save data.yml: " + ex.getMessage());
            }
        }
    }
}
