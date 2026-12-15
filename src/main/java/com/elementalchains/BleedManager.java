package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Bleeding: one state per victim (re-applying REFRESHES it, never stacks), a single shared
 * 1-second task that only runs while someone is bleeding.
 */
public final class BleedManager {
    private static final class State {
        int pulses;
        double perPulse;
        UUID source;
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, State> bleeding = new HashMap<>();
    private BukkitTask task;

    public BleedManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isBleeding(UUID uuid) {
        return bleeding.containsKey(uuid);
    }

    public void apply(LivingEntity victim, Player source) {
        int pulses = Math.max(1, (int) Math.round(plugin.num("chains.water.bleeding.duration-seconds", 8)));
        double total = plugin.num("chains.water.bleeding.total-damage", 6.0);
        victim.removePotionEffect(PotionEffectType.REGENERATION); // existing Regeneration is wiped
        State s = new State();
        s.pulses = pulses;
        s.perPulse = total / pulses;
        s.source = source == null ? null : source.getUniqueId();
        boolean fresh = bleeding.put(victim.getUniqueId(), s) == null;
        if (fresh && victim instanceof Player p) {
            plugin.actionBar(p, "bleeding");
        }
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        }
    }

    private void tick() {
        Iterator<Map.Entry<UUID, State>> it = bleeding.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, State> e = it.next();
            Entity ent = Bukkit.getEntity(e.getKey());
            if (!(ent instanceof LivingEntity victim) || !victim.isValid() || victim.isDead()) {
                it.remove();
                continue;
            }
            State s = e.getValue();
            Player src = s.source == null ? null : Bukkit.getPlayer(s.source);
            DamageUtil.trueDamage(victim, s.perPulse, src);

            Location chest = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
            plugin.fx().dust(chest, 6, 0.25, Color.fromRGB(170, 0, 0), 1.2f);
            plugin.fx().particle(Particle.BLOCK, chest, 6, 0.2, 0.3, 0.2, 0.0, Material.REDSTONE_BLOCK.createBlockData());

            if (--s.pulses <= 0) {
                it.remove();
            }
        }
        if (bleeding.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void remove(UUID uuid) {
        bleeding.remove(uuid);
    }

    public void clearAll() {
        bleeding.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
