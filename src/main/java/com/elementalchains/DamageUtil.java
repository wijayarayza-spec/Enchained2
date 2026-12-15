package com.elementalchains;

import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Applies exact ("true") damage: bypasses armor so "3 hearts" really is 3 hearts.
 * Lethal hits go through the normal damage pipeline so deaths are attributed and
 * death messages / drops work. While doing that, {@link #isInternal()} is true so
 * our own combat listener ignores the resulting event (no recursive procs).
 */
public final class DamageUtil {
    private static boolean internal;

    private DamageUtil() {
    }

    public static boolean isInternal() {
        return internal;
    }

    public static void trueDamage(LivingEntity victim, double amount, LivingEntity source) {
        if (amount <= 0 || victim == null || !victim.isValid() || victim.isDead()) {
            return;
        }
        if (victim instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
            return;
        }
        double hp = victim.getHealth();
        if (amount >= hp) {
            internal = true;
            try {
                if (source != null) {
                    victim.damage(Math.max(1000.0, hp * 100.0), source);
                } else {
                    victim.damage(Math.max(1000.0, hp * 100.0));
                }
            } finally {
                internal = false;
            }
        } else {
            victim.setHealth(hp - amount);
            victim.playHurtAnimation(0f);
        }
    }
}
