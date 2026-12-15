package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/** Subtle particles around players with an equipped chain. One shared task, a handful of particles. */
public final class AmbientEffects {
    private final ElementalChainsPlugin plugin;
    private int counter;

    public AmbientEffects(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public void tick() {
        counter++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            ChainType t = plugin.chains().getEquipped(p);
            if (t == null || p.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!plugin.getConfig().getBoolean(t.configPath() + ".ambient-particles", true)) {
                continue;
            }
            Location body = p.getLocation().add(0, 1.0, 0);
            Fx fx = plugin.fx();
            switch (t) {
                case LIGHTNING -> {
                    fx.particle(Particle.ELECTRIC_SPARK, body, 3, 0.4, 0.7, 0.4, 0.05);
                    if (counter % 2 == 0) {
                        fx.dust(body, 2, 0.45, Color.fromRGB(53, 200, 255), 1.0f);
                    }
                }
                case FIRE -> {
                    fx.particle(Particle.FLAME, body, 2, 0.3, 0.6, 0.3, 0.01);
                    if (counter % 3 == 0) {
                        fx.particle(Particle.LAVA, body, 1, 0.3, 0.4, 0.3, 0.0);
                    }
                }
                case WATER -> {
                    fx.particle(Particle.DRIPPING_WATER, body, 3, 0.35, 0.7, 0.35, 0.0);
                    if (TargetUtil.isUnderwater(p)) {
                        fx.particle(Particle.BUBBLE_POP, body, 2, 0.3, 0.5, 0.3, 0.01);
                    }
                }
                case AIR -> {
                    for (int k = 0; k < 2; k++) {
                        double a = counter * 0.7 + k * Math.PI;
                        double h = (counter % 8) * 0.25;
                        Location l = p.getLocation().add(Math.cos(a) * 0.8, h, Math.sin(a) * 0.8);
                        fx.particle(Particle.CLOUD, l, 1, 0.0, 0.0, 0.0, 0.0);
                    }
                }
                case EARTH -> {
                    fx.particle(Particle.HAPPY_VILLAGER, body, 1, 0.4, 0.6, 0.4, 0.0);
                    if (counter % 2 == 0) {
                        fx.particle(Particle.BLOCK, p.getLocation().add(0, 0.1, 0), 2, 0.3, 0.05, 0.3, 0.0,
                                Material.STONE.createBlockData());
                    }
                }
            }
            if (plugin.chains().getTier(p) >= 2) {
                tier2Aura(p, t, body);
            }
        }
    }

    /** Tier II: a denser, rotating elemental halo around the player. */
    private void tier2Aura(Player p, ChainType t, Location body) {
        Fx fx = plugin.fx();
        for (int k = 0; k < 3; k++) {
            double a = counter * 0.55 + k * (Math.PI * 2 / 3);
            double h = 0.3 + ((counter + k * 3) % 10) * 0.17;
            Location l = p.getLocation().add(Math.cos(a) * 0.95, h, Math.sin(a) * 0.95);
            switch (t) {
                case LIGHTNING -> {
                    fx.particle(Particle.ELECTRIC_SPARK, l, 2, 0.05, 0.05, 0.05, 0.02);
                    fx.dust(l, 1, 0.03, Color.fromRGB(110, 215, 255), 1.1f);
                }
                case FIRE -> {
                    fx.particle(Particle.FLAME, l, 1, 0.03, 0.03, 0.03, 0.005);
                    fx.particle(Particle.SMALL_FLAME, l, 1, 0.05, 0.05, 0.05, 0.0);
                    if (k == 0) {
                        fx.particle(Particle.SMOKE, l, 1, 0.05, 0.05, 0.05, 0.0);
                    }
                }
                case WATER -> {
                    fx.particle(Particle.DRIPPING_WATER, l, 1, 0.05, 0.05, 0.05, 0.0);
                    fx.dust(l, 1, 0.03, Color.fromRGB(60, 210, 255), 1.0f);
                    if (k == 0) {
                        fx.particle(Particle.BUBBLE_POP, l, 1, 0.1, 0.1, 0.1, 0.0);
                    }
                }
                case AIR -> {
                    fx.particle(Particle.CLOUD, l, 1, 0.02, 0.02, 0.02, 0.0);
                    fx.particle(Particle.END_ROD, l, 1, 0.02, 0.02, 0.02, 0.0);
                }
                case EARTH -> {
                    fx.particle(Particle.HAPPY_VILLAGER, l, 1, 0.05, 0.05, 0.05, 0.0);
                    fx.particle(Particle.BLOCK, l, 1, 0.05, 0.05, 0.05, 0.0, Material.MOSSY_COBBLESTONE.createBlockData());
                }
            }
        }
    }
}
