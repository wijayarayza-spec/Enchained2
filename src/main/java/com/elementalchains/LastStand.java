package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Tier II Earth passive: Resistance I while below the health threshold. It only ever removes the
 * Resistance it applied itself (infinite + flagged), and never overrides a Resistance from another source.
 */
public final class LastStand {
    private final ElementalChainsPlugin plugin;
    private final Set<UUID> active = new HashSet<>();

    public LastStand(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private PotionEffect ours() {
        return new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 0, true, false, true);
    }

    private boolean isOurs(PotionEffect e) {
        return e != null && e.isInfinite() && e.getAmplifier() == 0;
    }

    /** Evaluates one player right now. */
    public void check(Player p) {
        UUID id = p.getUniqueId();
        boolean eligible = plugin.chains().isTier2(p, ChainType.EARTH) && !p.isDead();
        double threshold = plugin.num("chains.earth.tier2.last-stand-hp", 7.0);
        boolean low = eligible && p.getHealth() < threshold;
        PotionEffect cur = p.getPotionEffect(PotionEffectType.RESISTANCE);
        if (low) {
            if (active.contains(id)) {
                if (cur == null) {
                    p.addPotionEffect(ours()); // removed by milk etc. -> reapply while still low
                }
            } else if (cur == null) {
                p.addPotionEffect(ours());
                active.add(id);
            } // else: resistance from another source - leave it alone, don't take ownership
        } else if (active.remove(id)) {
            if (isOurs(cur)) {
                p.removePotionEffect(PotionEffectType.RESISTANCE);
            }
        }
    }

    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (active.contains(p.getUniqueId()) || plugin.chains().isTier2(p, ChainType.EARTH)) {
                check(p);
            }
        }
    }

    public void clear(Player p) {
        if (active.remove(p.getUniqueId()) && isOurs(p.getPotionEffect(PotionEffectType.RESISTANCE))) {
            p.removePotionEffect(PotionEffectType.RESISTANCE);
        }
    }
}
