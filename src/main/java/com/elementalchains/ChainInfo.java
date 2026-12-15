package com.elementalchains;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds the (MiniMessage) description lines shown in the GUI, item lore and /chains info. */
public final class ChainInfo {
    private ChainInfo() {
    }

    static String fmt(double d) {
        if (d == Math.rint(d)) {
            return String.valueOf((long) d);
        }
        return String.format(Locale.ROOT, "%.1f", d);
    }

    private static void add(List<String> l, String passiveOrSpecial) {
        l.add("<gray> - <white>" + passiveOrSpecial);
    }

    /** Tier I lines, plus the Tier II section when tier >= 2. */
    public static List<String> describe(ElementalChainsPlugin pl, ChainType t, int tier) {
        List<String> l = describe(pl, t);
        if (tier >= 2) {
            l.add("");
            l.addAll(describeTier2(pl, t));
        }
        return l;
    }

    /** The Tier II section: passive + right-click ability. */
    public static List<String> describeTier2(ElementalChainsPlugin pl, ChainType t) {
        FileConfiguration c = pl.getConfig();
        String p = t.configPath() + ".tier2";
        List<String> l = new ArrayList<>();
        l.add("<gradient:#FFD24A:#FF8A00><bold>TIER II</bold></gradient> <gray>(keeps all Tier I abilities)");
        switch (t) {
            case LIGHTNING -> {
                l.add("<gold>Passive: <white>Lightning Speed");
                add(l, "Permanent Speed " + roman(c.getInt(p + ".speed-amplifier", 1) + 1));
                l.add("<gold>Right-click: <white>Lightning Dash");
                add(l, "Dash " + fmt(c.getDouble(p + ".dash.distance", 8)) + " blocks where you look");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".dash.cooldown-seconds", 20)) + "s");
            }
            case FIRE -> {
                l.add("<gold>Passive: <white>Basalt Walker");
                add(l, "Walk over lava - it turns to basalt");
                l.add("<gold>Right-click: <white>Fireball");
                add(l, "1st click: summon above your head");
                add(l, "2nd click: launch - " + fmt(c.getDouble(p + ".fireball.damage", 7) / 2.0) + " hearts, no block damage");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".fireball.cooldown-seconds", 120)) + "s");
            }
            case WATER -> {
                l.add("<gold>Passive: <white>Dolphin's Grace I");
                l.add("<gold>Right-click: <white>Shark Bite");
                add(l, "A shark mouth rises under your last-hit");
                add(l, "target (within " + fmt(c.getDouble(p + ".bite.range", 10)) + " blocks): " + fmt(c.getDouble(p + ".bite.damage", 7) / 2.0) + " hearts,");
                add(l, "Slowness II, and you heal " + fmt(c.getDouble(p + ".bite.heal", 3) / 2.0) + " hearts");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".bite.cooldown-seconds", 30)) + "s");
            }
            case AIR -> {
                l.add("<gold>Passive: <white>Triple Jump");
                add(l, "Jump three times before landing");
                l.add("<gold>Right-click: <white>Nimbus Cloud");
                add(l, "Summon a rideable cloud (only you steer it)");
                add(l, "Enemies it touches levitate + get nauseous");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".nimbus.cooldown-seconds", 45)) + "s");
            }
            case EARTH -> {
                l.add("<gold>Passive: <white>Last Stand");
                add(l, "Resistance I while below " + fmt(c.getDouble(p + ".last-stand-hp", 7) / 2.0) + " hearts");
                l.add("<gold>Right-click: <white>Earth Drill <gray>(hold, release to fire)");
                add(l, "Charge 1-3s for 1-3 hearts of damage");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".drill.cooldown-seconds", 30)) + "s");
            }
        }
        return l;
    }

    public static List<String> describe(ElementalChainsPlugin pl, ChainType t) {
        FileConfiguration c = pl.getConfig();
        String p = t.configPath();
        List<String> l = new ArrayList<>();
        switch (t) {
            case LIGHTNING -> {
                l.add("<gray><italic>Channel the fury of the storm.");
                l.add("");
                l.add("<gold>Passive: <white>Lightning Streak");
                add(l, "Every " + c.getInt(p + ".streak.hits-required", 5) + " consecutive melee hits on the");
                add(l, "same target call a lightning bolt");
                add(l, fmt(c.getDouble(p + ".streak.damage", 4) / 2.0) + " hearts - a miss resets the streak");
                l.add("<gold>Special: <white>Lightning Bolt <gray>(press <white>F</white> with an empty offhand)");
                add(l, "Fires a lightning projectile: " + fmt(c.getDouble(p + ".bolt.damage", 6) / 2.0) + " hearts");
                add(l, "and Paralyzed for " + fmt(c.getDouble(p + ".bolt.paralyze-seconds", 3)) + "s");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".bolt.cooldown-seconds", 65)) + "s");
            }
            case FIRE -> {
                l.add("<gray><italic>Forged in molten lava.");
                l.add("");
                l.add("<gold>Passive:");
                add(l, "Permanent Fire Resistance");
                l.add("<gold>Special: <white>Healing Fire Circle <gray>(press <white>F</white> with an empty offhand)");
                add(l, "A ring of fire with a Magma Cube core for " + fmt(c.getDouble(p + ".circle.duration-seconds", 30)) + "s");
                add(l, "Heals ONLY you while you stand inside");
                add(l, "If the core is killed, the circle ends");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".circle.cooldown-seconds", 60)) + "s");
            }
            case WATER -> {
                l.add("<gray><italic>Born from the deep ocean.");
                l.add("");
                l.add("<gold>Passive:");
                add(l, "Permanent Water Breathing");
                l.add("<gold>Special: <white>Shark <gray>(press <white>F</white> with an empty offhand)");
                add(l, "A shark bites your nearest enemy once for");
                add(l, fmt(c.getDouble(p + ".shark.damage", 6) / 2.0) + " hearts, then vanishes");
                add(l, "Bleeding for " + fmt(c.getDouble(p + ".bleeding.duration-seconds", 8)) + "s: " + fmt(c.getDouble(p + ".bleeding.total-damage", 6) / 2.0) + " hearts, no healing");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".shark.cooldown-seconds", 60)) + "s");
            }
            case AIR -> {
                l.add("<gray><italic>Light as the wind itself.");
                l.add("");
                l.add("<gold>Passive:");
                add(l, "Double Jump (resets on landing)");
                l.add("<gold>Special: <gray>(press <white>F</white> with an empty offhand)");
                add(l, "Wind Burst pushes enemies within " + fmt(c.getDouble(p + ".burst.radius", 8)) + " blocks");
                add(l, "away and slows them for " + fmt(c.getDouble(p + ".burst.slowness-seconds", 3)) + "s");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".burst.cooldown-seconds", 60)) + "s");
            }
            case EARTH -> {
                l.add("<gray><italic>Heavy as the mountain.");
                l.add("");
                l.add("<gold>Passive:");
                add(l, "Permanent Haste " + roman(c.getInt(p + ".haste-amplifier", 0) + 1));
                l.add("<gold>Special: <gray>(press <white>F</white> with an empty offhand)");
                add(l, "Tremor stuns enemy players within " + fmt(c.getDouble(p + ".tremor.radius", 10)) + " blocks");
                add(l, "for " + fmt(c.getDouble(p + ".tremor.stun-seconds", 3)) + "s (no moving, jumping or attacking)");
                l.add("<gold>Cooldown: <white>" + fmt(c.getDouble(p + ".tremor.cooldown-seconds", 65)) + "s");
            }
        }
        return l;
    }

    private static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }
}
