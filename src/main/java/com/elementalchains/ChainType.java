package com.elementalchains;

import org.bukkit.NamespacedKey;

import java.util.Locale;

/** The five elemental chains. */
public enum ChainType {
    LIGHTNING("lightning", "Lightning Chain", "#35C8FF"),
    FIRE("fire", "Fire Chain", "#FF6A1A"),
    WATER("water", "Water Chain", "#2EC4F0"),
    AIR("air", "Air Chain", "#DDF3FF"),
    EARTH("earth", "Earth Chain", "#5FAE3C");

    private final String id;
    private final String displayName;
    private final String color;

    ChainType(String id, String displayName, String color) {
        this.id = id;
        this.displayName = displayName;
        this.color = color;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String color() {
        return color;
    }

    public String configPath() {
        return "chains." + id;
    }

    /** MiniMessage-formatted name, e.g. {@code <color:#35C8FF><bold>Lightning Chain</bold></color>}. */
    public String coloredName() {
        return "<color:" + color + "><bold>" + displayName + "</bold></color>";
    }

    /** Key of the item model defined in the resource pack (assets/elementalchains/items/&lt;id&gt;_chain.json). */
    public NamespacedKey modelKey() {
        return NamespacedKey.fromString("elementalchains:" + id + "_chain");
    }

    /** Item model for the given tier (2 = evolved appearance). */
    public NamespacedKey modelKey(int tier) {
        return NamespacedKey.fromString("elementalchains:" + id + (tier >= 2 ? "_chain_t2" : "_chain"));
    }

    public static ChainType fromString(String input) {
        if (input == null) {
            return null;
        }
        String n = input.trim().toLowerCase(Locale.ROOT);
        if (n.endsWith("_chain")) {
            n = n.substring(0, n.length() - 6);
        } else if (n.endsWith(" chain")) {
            n = n.substring(0, n.length() - 6);
        }
        for (ChainType t : values()) {
            if (t.id.equals(n)) {
                return t;
            }
        }
        return null;
    }
}
