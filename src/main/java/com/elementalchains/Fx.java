package com.elementalchains;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;

import java.util.List;

/** Particle + sound helpers that respect the config (particle multiplier, sound lists). */
public final class Fx {
    private final ElementalChainsPlugin plugin;

    public Fx(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private int scaled(int base) {
        if (!plugin.getConfig().getBoolean("particles.enabled", true) || base <= 0) {
            return 0;
        }
        double m = plugin.getConfig().getDouble("particles.multiplier", 1.0);
        if (m <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(base * m));
    }

    public void particle(Particle type, Location loc, int count, double ox, double oy, double oz, double speed) {
        int c = scaled(count);
        World w = loc.getWorld();
        if (c <= 0 || w == null) {
            return;
        }
        w.spawnParticle(type, loc, c, ox, oy, oz, speed);
    }

    public <T> void particle(Particle type, Location loc, int count, double ox, double oy, double oz, double speed, T data) {
        int c = scaled(count);
        World w = loc.getWorld();
        if (c <= 0 || w == null) {
            return;
        }
        w.spawnParticle(type, loc, c, ox, oy, oz, speed, data);
    }

    public void dust(Location loc, int count, double spread, Color color, float size) {
        particle(Particle.DUST, loc, count, spread, spread, spread, 0.0, new Particle.DustOptions(color, size));
    }

    /** Plays every "key volume pitch" entry of the config list at the given path. */
    public void sounds(Location loc, String configPath) {
        World w = loc.getWorld();
        if (w == null) {
            return;
        }
        List<String> list = plugin.getConfig().getStringList(configPath);
        for (String entry : list) {
            String[] p = entry.trim().split("\\s+");
            if (p.length == 0 || p[0].isEmpty()) {
                continue;
            }
            float vol = 1.0f;
            float pitch = 1.0f;
            try {
                if (p.length > 1) {
                    vol = Float.parseFloat(p[1]);
                }
                if (p.length > 2) {
                    pitch = Float.parseFloat(p[2]);
                }
            } catch (NumberFormatException ex) {
                plugin.getLogger().warning("Invalid sound entry '" + entry + "' at " + configPath);
                continue;
            }
            w.playSound(loc, p[0], SoundCategory.PLAYERS, vol, pitch);
        }
    }
}
