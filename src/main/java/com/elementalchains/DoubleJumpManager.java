package com.elementalchains;

import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Double jump via the classic allow-flight trick: on the ground the player is allowed to "fly";
 * the first flight toggle in mid-air is cancelled and turned into a boost, then flight
 * permission is removed until they touch the ground again. A PDC marker remembers that WE
 * granted flight, so a crash can never leave someone permanently able to fly.
 */
public final class DoubleJumpManager {
    private final ElementalChainsPlugin plugin;
    private final Set<UUID> granted = new HashSet<>();
    /** air jumps still available before landing (Tier I: 1, Tier II: 2). */
    private final java.util.Map<UUID, Integer> jumpsLeft = new java.util.HashMap<>();
    private final java.util.Map<UUID, Integer> lastJumpTick = new java.util.HashMap<>();
    private final NamespacedKey marker;

    public DoubleJumpManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.marker = new NamespacedKey(plugin, "dj_flight");
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("chains.air.double-jump.enabled", true);
    }

    private static boolean survivalLike(Player p) {
        GameMode gm = p.getGameMode();
        return gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE;
    }

    private int maxAirJumps(Player p) {
        return plugin.chains().getTier(p) >= 2 ? 2 : 1;
    }

    /** Air jumps left (for the HUD). */
    public int jumpsLeft(Player p) {
        if (granted.contains(p.getUniqueId())) {
            return jumpsLeft.getOrDefault(p.getUniqueId(), maxAirJumps(p));
        }
        return jumpsLeft.getOrDefault(p.getUniqueId(), 0);
    }

    public int maxJumps(Player p) {
        return maxAirJumps(p);
    }

    /** Called from the move listener - must stay cheap. */
    public void onMove(Player p) {
        if (granted.contains(p.getUniqueId()) || plugin.chains().getEquipped(p) != ChainType.AIR || !enabled()) {
            return;
        }
        refresh(p);
    }

    /** Grants the (single) air jump if the player is grounded and eligible. */
    public void refresh(Player p) {
        if (!enabled() || plugin.chains().getEquipped(p) != ChainType.AIR) {
            return;
        }
        if (granted.contains(p.getUniqueId()) || !survivalLike(p) || !p.isOnGround() || p.getAllowFlight()) {
            return;
        }
        Integer lj = lastJumpTick.get(p.getUniqueId());
        if (lj != null && org.bukkit.Bukkit.getCurrentTick() - lj < 6) {
            return; // stale "on ground" report right after a jump
        }
        p.setAllowFlight(true);
        granted.add(p.getUniqueId());
        jumpsLeft.put(p.getUniqueId(), maxAirJumps(p));
        p.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);
    }

    /** Handles a flight toggle. Returns true if the event belongs to us and must be cancelled. */
    public boolean onToggleFlight(Player p) {
        UUID id = p.getUniqueId();
        if (!granted.remove(id)) {
            return false;
        }
        p.getPersistentDataContainer().remove(marker);
        p.setFlying(false);
        p.setAllowFlight(false);
        if (!enabled() || plugin.stun().isStunned(p) || plugin.chains().getEquipped(p) != ChainType.AIR) {
            jumpsLeft.remove(id);
            return true;
        }
        int left = jumpsLeft.getOrDefault(id, 1) - 1;
        jumpsLeft.put(id, Math.max(0, left));
        int jumpIndex = maxAirJumps(p) - left; // 1 = first air jump, 2 = second (third overall)
        boolean third = plugin.chains().getTier(p) >= 2 && jumpIndex >= 2;
        lastJumpTick.put(id, org.bukkit.Bukkit.getCurrentTick());

        Vector dir = p.getLocation().getDirection().setY(0);
        Vector v = p.getVelocity();
        double forward = plugin.num("chains.air.double-jump.forward-strength", 0.35) * (third ? 1.6 : 1.0);
        if (dir.lengthSquared() > 1.0E-4 && forward > 0) {
            dir.normalize().multiply(forward);
            v.setX(v.getX() * 0.5 + dir.getX());
            v.setZ(v.getZ() * 0.5 + dir.getZ());
        }
        v.setY(third ? plugin.num("chains.air.tier2.triple-jump.third-vertical-strength", 1.1)
                : plugin.num("chains.air.double-jump.vertical-strength", 0.85));
        p.setVelocity(v);
        p.setFallDistance(Math.min(p.getFallDistance(), 3.0f));

        var loc = p.getLocation().add(0, 0.1, 0);
        plugin.fx().particle(Particle.CLOUD, loc, third ? 40 : 14, 0.35, 0.05, 0.35, third ? 0.12 : 0.04);
        plugin.fx().particle(Particle.POOF, loc, third ? 16 : 6, 0.3, 0.05, 0.3, 0.02);
        if (third) { // stronger wind effect on the third jump
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16;
                plugin.fx().particle(Particle.CLOUD, loc.clone().add(Math.cos(a) * 0.9, 0.1, Math.sin(a) * 0.9), 1, 0.0, 0.0, 0.0, 0.0);
            }
            plugin.fx().particle(Particle.SWEEP_ATTACK, loc, 3, 0.5, 0.1, 0.5, 0.0);
            plugin.fx().sounds(loc, "chains.air.tier2.triple-jump.sounds");
        } else {
            plugin.fx().sounds(loc, "chains.air.double-jump.sounds");
        }
        if (left > 0) { // allow the next air jump a moment later
            org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && survivalLike(p) && !p.isOnGround() && plugin.chains().getEquipped(p) == ChainType.AIR
                        && !granted.contains(id)) {
                    p.setAllowFlight(true);
                    granted.add(id);
                    p.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);
                }
            }, 3L);
        }
        return true;
    }

    /** Takes back flight permission we granted (unequip, quit, death...). */
    public void revoke(Player p) {
        jumpsLeft.remove(p.getUniqueId());
        boolean ours = granted.remove(p.getUniqueId());
        if (ours || p.getPersistentDataContainer().has(marker, PersistentDataType.BYTE)) {
            p.getPersistentDataContainer().remove(marker);
            if (survivalLike(p)) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
    }

    /** Game mode changed: forget our grant without touching the new mode's flight rules. */
    public void forget(Player p) {
        granted.remove(p.getUniqueId());
        p.getPersistentDataContainer().remove(marker);
    }

    /** On join: clear flight that a previous session granted and never revoked (crash safety). */
    public void cleanupStale(Player p) {
        if (p.getPersistentDataContainer().has(marker, PersistentDataType.BYTE)) {
            p.getPersistentDataContainer().remove(marker);
            if (survivalLike(p)) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
    }

    public boolean isGranted(UUID uuid) {
        return granted.contains(uuid);
    }
}
