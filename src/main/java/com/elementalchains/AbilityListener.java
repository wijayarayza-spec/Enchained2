package com.elementalchains;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.UUID;

/** F-key abilities, double jump, stun/paralysis enforcement, bleeding heal-block, fire core rules. */
public final class AbilityListener implements Listener {
    private final ElementalChainsPlugin plugin;

    public AbilityListener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private static String configBase(ChainType t) {
        return switch (t) {
            case LIGHTNING -> "chains.lightning.bolt";
            case FIRE -> "chains.fire.circle";
            case WATER -> "chains.water.shark";
            case AIR -> "chains.air.burst";
            case EARTH -> "chains.earth.tremor";
        };
    }

    // ---------------------------------------------------------- F key (swap hands)

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        ChainType type = plugin.chains().getEquipped(p);
        if (type == null) {
            return;
        }
        // getMainHandItem() = the item that would move INTO the main hand = the current offhand item.
        ItemStack offhand = e.getMainHandItem();
        if (offhand != null && !offhand.getType().isAir()) {
            return; // offhand is not empty -> vanilla swap, no ability
        }
        if (p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        boolean cancelOnCooldown = plugin.getConfig().getBoolean(configBase(type) + ".cancel-swap-on-cooldown", true);
        boolean onCooldown = plugin.chains().remainingMs(p, type.id()) > 0;
        if (plugin.stun().isStunned(p)) {
            e.setCancelled(true);
            plugin.actionBar(p, "stunned");
            return;
        }
        if (onCooldown && !cancelOnCooldown) {
            return; // let the normal swap happen (SoulListener still protects the bound chain item)
        }
        e.setCancelled(true);
        plugin.abilities().use(p, type);
    }

    // ------------------------------------------------------------ double jump

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent e) {
        if (!e.isFlying()) {
            return;
        }
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (plugin.doubleJump().onToggleFlight(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onGameMode(PlayerGameModeChangeEvent e) {
        plugin.doubleJump().forget(e.getPlayer());
    }

    // -------------------------------------------------- movement (stun + landing)

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedPosition()) {
            return;
        }
        Player p = e.getPlayer();
        if (plugin.stun().hasAny() && plugin.stun().isStunned(p)) {
            Location from = e.getFrom();
            Location to = e.getTo();
            boolean horizontal = from.getX() != to.getX() || from.getZ() != to.getZ();
            boolean up = to.getY() > from.getY();
            if (horizontal || up) {
                Location n = to.clone();
                n.setX(from.getX());
                n.setZ(from.getZ());
                if (up) {
                    n.setY(from.getY()); // no jumping; falling is still allowed
                }
                e.setTo(n);
            }
            return;
        }
        plugin.doubleJump().onMove(p);
    }

    // ------------------------------------------------ stun / paralysis: attacks

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStunnedAttack(EntityDamageByEntityEvent e) {
        if (plugin.stun().hasAny() && e.getDamager() instanceof Player p && plugin.stun().isStunned(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStunnedShoot(ProjectileLaunchEvent e) {
        if (plugin.stun().hasAny() && e.getEntity().getShooter() instanceof Player p && plugin.stun().isStunned(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStunnedTeleport(PlayerTeleportEvent e) {
        if (!plugin.stun().hasAny() || !plugin.stun().isStunned(e.getPlayer())) {
            return;
        }
        PlayerTeleportEvent.TeleportCause c = e.getCause();
        if (c == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || c == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) {
            e.setCancelled(true); // can't teleport out of a stun
        }
    }

    // ------------------------------------------------------------- bleeding

    /** While bleeding, ALL healing is blocked (natural, golden apples, potions, stew, other plugins). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (!plugin.getConfig().getBoolean("chains.water.bleeding.block-all-healing", true)) {
            return;
        }
        if (plugin.bleed().isBleeding(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    /** While bleeding, a new Regeneration effect (golden apple, potion, stew...) cannot be applied. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim) || !plugin.bleed().isBleeding(victim.getUniqueId())) {
            return;
        }
        PotionEffect added = e.getNewEffect();
        if (added != null && added.getType().equals(PotionEffectType.REGENERATION)) {
            e.setCancelled(true);
        }
    }

    // ------------------------------------------------------ fire core protection

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCoreDamaged(EntityDamageByEntityEvent e) {
        UUID coreOwner = plugin.fireCircles().coreOwner(e.getEntity());
        if (coreOwner == null || plugin.getConfig().getBoolean("chains.fire.circle.core.owner-can-damage", false)) {
            return;
        }
        UUID attacker = null;
        if (e.getDamager() instanceof Player p) {
            attacker = p.getUniqueId();
        } else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p.getUniqueId();
        }
        if (coreOwner.equals(attacker)) {
            e.setCancelled(true); // the owner cannot accidentally destroy their own core
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCoreSplit(SlimeSplitEvent e) {
        if (plugin.fireCircles().isCore(e.getEntity())) {
            e.setCancelled(true); // no mini magma cubes when the core dies
        }
    }

    // --------------------------------------------------------------- death

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (plugin.fireCircles().isCore(e.getEntity())) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            plugin.fireCircles().onCoreDeath(e.getEntity());
            return;
        }
        UUID id = e.getEntity().getUniqueId();
        plugin.bleed().remove(id);
        plugin.fireCircles().remove(id);
        plugin.stun().release(id);
        if (e.getEntity() instanceof Player p) {
            plugin.doubleJump().forget(p);
            plugin.tier2().cleanup(p); // fireball, nimbus, drill charge, basalt path, last stand...
        }
    }
}
