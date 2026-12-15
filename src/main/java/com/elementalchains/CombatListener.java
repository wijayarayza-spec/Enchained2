package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lightning Streak: every N (default 5) consecutive successful melee hits on the SAME target call a
 * lightning bolt on it. The streak resets on a miss (an arm swing with no hit), when the target
 * changes, or after a timeout. Bolt damage is applied through DamageUtil, so it never counts as a hit.
 */
public final class CombatListener implements Listener {
    private static final class Streak {
        UUID target;
        int count;
        long lastHitMs;
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, Streak> streaks = new HashMap<>();
    private final Map<UUID, Integer> lastHitTick = new HashMap<>();
    /** owner -> {target, time}: used by Tier II Shark Bite. */
    private final Map<UUID, Object[]> lastTarget = new HashMap<>();

    public CombatListener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public void forget(UUID id) {
        streaks.remove(id);
        lastHitTick.remove(id);
        lastTarget.remove(id);
    }

    /** The last player/mob this owner successfully hit (within memoryMs, 0 = no limit), or null. */
    public UUID lastHit(UUID owner, long memoryMs) {
        Object[] t = lastTarget.get(owner);
        if (t == null) {
            return null;
        }
        if (memoryMs > 0 && System.currentTimeMillis() - (Long) t[1] > memoryMs) {
            return null;
        }
        return (UUID) t[0];
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMeleeHit(EntityDamageByEntityEvent e) {
        if (DamageUtil.isInternal()) {
            return;
        }
        if (e.getCause() != DamageCause.ENTITY_ATTACK || !(e.getDamager() instanceof Player owner)
                || !(e.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        ChainType type = plugin.chains().getEquipped(owner);
        if (type != ChainType.LIGHTNING && type != ChainType.WATER) {
            return;
        }
        if (e.getFinalDamage() <= 0 || !plugin.targets().isValidEnemy(owner, victim)) {
            return; // blocked / not a valid target -> not a successful hit (the swing counts as a miss)
        }
        UUID id = owner.getUniqueId();
        if (type == ChainType.WATER) {
            if (plugin.chains().getTier(owner) >= 2) {
                lastTarget.put(id, new Object[]{victim.getUniqueId(), System.currentTimeMillis()});
            }
            return;
        }
        lastHitTick.put(id, Bukkit.getCurrentTick());

        long now = System.currentTimeMillis();
        long timeoutMs = (long) (plugin.num("chains.lightning.streak.timeout-seconds", 4.0) * 1000);
        Streak s = streaks.computeIfAbsent(id, k -> new Streak());
        if (!victim.getUniqueId().equals(s.target) || (timeoutMs > 0 && now - s.lastHitMs > timeoutMs)) {
            s.target = victim.getUniqueId();
            s.count = 0;
        }
        s.count++;
        s.lastHitMs = now;
        int needed = Math.max(1, plugin.getConfig().getInt("chains.lightning.streak.hits-required", 5));
        if (plugin.getConfig().getBoolean("chains.lightning.streak.show-actionbar", false)) { // off by default: it would hide the HUD
            plugin.actionBar(owner, "streak", "count", String.valueOf(Math.min(s.count, needed)), "needed", String.valueOf(needed));
        }
        if (s.count >= needed) {
            s.count = 0;
            // Next tick: the original hit's damage has been applied by then.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (owner.isOnline() && !owner.isDead() && plugin.chains().getEquipped(owner) == ChainType.LIGHTNING) {
                    strike(owner, victim);
                }
            });
        }
    }

    /** A swing that is not followed by a hit within ~2 ticks is a miss and resets the streak. */
    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) {
            return;
        }
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Streak s = streaks.get(id);
        if (s == null || s.count == 0 || plugin.chains().getEquipped(p) != ChainType.LIGHTNING) {
            return;
        }
        final int tick = Bukkit.getCurrentTick();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Integer lh = lastHitTick.get(id);
            if (lh == null || lh < tick - 1) {
                Streak st = streaks.get(id);
                if (st != null) {
                    st.count = 0;
                }
            }
        }, 2L);
    }

    private void strike(Player owner, LivingEntity victim) {
        if (!victim.isValid() || victim.isDead() || !plugin.targets().isValidEnemy(owner, victim)) {
            return;
        }
        Location loc = victim.getLocation();
        World w = loc.getWorld();
        if (w == null) {
            return;
        }
        // Visual + thunder only: a cosmetic strike can never ignite or damage the owner.
        w.strikeLightningEffect(loc);
        plugin.fx().sounds(loc, "chains.lightning.sounds");
        Location chest = loc.clone().add(0, victim.getHeight() * 0.5, 0);
        plugin.fx().particle(Particle.ELECTRIC_SPARK, chest, 40, 0.5, 0.8, 0.5, 0.25);
        plugin.fx().dust(chest, 30, 0.6, Color.fromRGB(53, 200, 255), 1.5f);
        DamageUtil.trueDamage(victim, plugin.num("chains.lightning.streak.damage", 4.0), owner);
        plugin.debug(owner.getName() + " streak-lightning on " + victim.getName());
    }
}
