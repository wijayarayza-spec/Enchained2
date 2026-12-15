package com.elementalchains;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ownership, soul binding, tiers, passives, items and cooldowns.
 * "Bound chain" == the stored {@code equipped} chain: once set it can only be cleared by a
 * Chain Remove item (or the admin /chains remove command).
 */
public final class ChainManager {
    private final ElementalChainsPlugin plugin;
    private final NamespacedKey typeKey;
    private final NamespacedKey boundKey;
    private final NamespacedKey tierKey;
    private final NamespacedKey removerKey;
    private final NamespacedKey evolveKey;
    private final NamespacedKey bookKey;

    public ChainManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.typeKey = new NamespacedKey(plugin, "chain_type");
        this.boundKey = new NamespacedKey(plugin, "bound_owner");
        this.tierKey = new NamespacedKey(plugin, "chain_tier");
        this.removerKey = new NamespacedKey(plugin, "chain_remover");
        this.evolveKey = new NamespacedKey(plugin, "evolve_soul");
        this.bookKey = new NamespacedKey(plugin, "book_of_chain");
    }

    // ------------------------------------------------------------------ state

    public boolean isEnabled(ChainType t) {
        return plugin.getConfig().getBoolean(t.configPath() + ".enabled", true);
    }

    /** The bound chain even if it is currently disabled in the config. */
    public ChainType getBound(Player p) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        return d == null ? null : d.equipped;
    }

    /** The bound chain, or null (also null if that chain is disabled in the config). */
    public ChainType getEquipped(Player p) {
        ChainType t = getBound(p);
        return (t == null || !isEnabled(t)) ? null : t;
    }

    /** 1 or 2; 1 when nothing is bound. */
    public int getTier(Player p) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        return (d == null || d.equipped == null) ? 1 : d.tier;
    }

    /** True if the player has an enabled bound chain that is evolved to Tier II. */
    public boolean isTier2(Player p, ChainType type) {
        return getEquipped(p) == type && getTier(p) >= 2;
    }

    public boolean owns(UUID uuid, ChainType t) {
        if (plugin.getConfig().getBoolean("settings.free-for-all", false)) {
            return true;
        }
        PlayerData d = plugin.data().peek(uuid);
        return d != null && d.owned.contains(t);
    }

    public void grant(UUID uuid, ChainType t) {
        plugin.data().get(uuid).owned.add(t);
        plugin.data().markDirty();
    }

    /** Binds the player's soul to the chain (Tier I). Fails if already bound to a different chain. */
    public boolean equip(Player p, ChainType type) {
        if (!isEnabled(type)) {
            plugin.send(p, "chain-disabled", "chain", type.coloredName());
            return false;
        }
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.equipped != null) {
            if (d.equipped == type) {
                ensureBoundItem(p);
                plugin.send(p, "already-equipped", "chain", type.coloredName());
                return true;
            }
            plugin.send(p, "already-bound", "chain", d.equipped.coloredName());
            return false;
        }
        if (!owns(p.getUniqueId(), type)) {
            plugin.send(p, "not-owned", "chain", type.coloredName());
            return false;
        }
        bindInternal(p, d, type);
        plugin.send(p, "equipped", "chain", type.coloredName());
        return true;
    }

    /** Book of Chain: grants + binds a Tier I chain without any further confirmation. */
    public boolean bindDirect(Player p, ChainType type) {
        PlayerData d = plugin.data().get(p.getUniqueId());
        if (d.equipped != null || !isEnabled(type)) {
            return false;
        }
        d.owned.add(type);
        bindInternal(p, d, type);
        return true;
    }

    private void bindInternal(Player p, PlayerData d, ChainType type) {
        d.equipped = type;
        d.tier = 1;
        d.boundAt = System.currentTimeMillis();
        plugin.data().markDirty();
        applyPassive(p, type);
        if (type == ChainType.AIR) {
            plugin.doubleJump().refresh(p);
        }
        ensureBoundItem(p);
        plugin.getLogger().info(p.getName() + " bound their soul to the " + type.displayName());
    }

    /** Evolve Soul: Tier I -> Tier II. Returns false if the player cannot evolve. */
    public boolean evolve(Player p) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        if (d == null || d.equipped == null || d.tier >= 2 || !isEnabled(d.equipped)) {
            return false;
        }
        d.tier = 2;
        plugin.data().markDirty();
        applyPassive(p, d.equipped);
        ensureBoundItem(p); // swaps the item for its Tier II model
        plugin.getLogger().info(p.getName() + " evolved their " + d.equipped.displayName() + " to Tier II");
        return true;
    }

    /**
     * Clears the binding (Chain Remove / admin only). Returns the chain that was bound, or null.
     * @param revokeOwnership also forget that the player owns that chain
     */
    public ChainType unbind(Player p, boolean revokeOwnership) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        if (d == null || d.equipped == null) {
            return null;
        }
        ChainType old = d.equipped;
        cleanup(p, old);
        d.equipped = null;
        d.tier = 1;
        d.boundAt = 0L;
        if (revokeOwnership) {
            d.owned.remove(old);
        }
        plugin.data().markDirty();
        stripBoundItems(p);
        return old;
    }

    /** Admin: removes everything a player owns and has bound. */
    public void revokeAll(Player p) {
        unbind(p, false);
        PlayerData d = plugin.data().get(p.getUniqueId());
        d.owned.clear();
        plugin.data().markDirty();
        stripChainItems(p);
    }

    /** Stops everything tied to the chain a player had bound (all tiers). */
    private void cleanup(Player p, ChainType old) {
        removePassive(p, old);
        plugin.fireCircles().remove(p.getUniqueId());
        plugin.doubleJump().revoke(p);
        plugin.tier2().cleanup(p);
    }

    /** Called when a player leaves: clean up transient state without changing saved data. */
    public void onQuit(Player p) {
        ChainType b = getBound(p);
        if (b != null) {
            removePassive(p, b);
        }
        plugin.fireCircles().remove(p.getUniqueId());
        plugin.doubleJump().revoke(p);
        plugin.tier2().cleanup(p);
    }

    /** Re-applies everything for the bound chain (join, respawn, reload). */
    public void refresh(Player p) {
        ensureBoundItem(p);
        ChainType t = getEquipped(p);
        if (t == null) {
            return;
        }
        applyPassive(p, t);
        if (t == ChainType.AIR) {
            plugin.doubleJump().refresh(p);
        }
    }

    // --------------------------------------------------------------- passives

    private PotionEffect eff(PotionEffectType type, int amp) {
        return new PotionEffect(type, PotionEffect.INFINITE_DURATION, Math.max(0, amp), true, false, true);
    }

    /** Permanent potion passives of a chain at the given tier (Tier II keeps all Tier I passives). */
    private List<PotionEffect> passiveEffects(ChainType t, int tier) {
        List<PotionEffect> l = new ArrayList<>();
        switch (t) {
            case FIRE -> l.add(eff(PotionEffectType.FIRE_RESISTANCE, plugin.getConfig().getInt("chains.fire.fire-resistance-amplifier", 0)));
            case WATER -> {
                l.add(eff(PotionEffectType.WATER_BREATHING, 0));
                if (tier >= 2) {
                    l.add(eff(PotionEffectType.DOLPHINS_GRACE, plugin.getConfig().getInt("chains.water.tier2.dolphins-grace-amplifier", 0)));
                }
            }
            case EARTH -> l.add(eff(PotionEffectType.HASTE, plugin.getConfig().getInt("chains.earth.haste-amplifier", 0)));
            case LIGHTNING -> {
                if (tier >= 2) {
                    l.add(eff(PotionEffectType.SPEED, plugin.getConfig().getInt("chains.lightning.tier2.speed-amplifier", 1)));
                }
            }
            default -> {
            }
        }
        return l;
    }

    public void applyPassive(Player p, ChainType t) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        int tier = (d == null || d.equipped != t) ? 1 : d.tier;
        for (PotionEffect e : passiveEffects(t, tier)) {
            PotionEffect cur = p.getPotionEffect(e.getType());
            if (cur != null && cur.isInfinite() && cur.getAmplifier() == e.getAmplifier()) {
                continue;
            }
            if (cur != null && cur.getAmplifier() > e.getAmplifier()) {
                continue; // never downgrade a stronger effect from elsewhere
            }
            p.addPotionEffect(e);
        }
    }

    public void removePassive(Player p, ChainType t) {
        for (PotionEffect e : passiveEffects(t, 2)) { // Tier II list is a superset of Tier I
            PotionEffect cur = p.getPotionEffect(e.getType());
            if (cur != null && cur.isInfinite()) {
                p.removePotionEffect(e.getType());
            }
        }
    }

    /** Periodic task: re-applies passives that were cleared and makes sure the bound item exists. */
    public void maintainPassives() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            ChainType t = getEquipped(p);
            if (t != null) {
                applyPassive(p, t);
            }
            if (getBound(p) != null || hasAnyBoundItem(p)) {
                ensureBoundItem(p);
            }
        }
    }

    // --------------------------------------------------------------- cooldowns

    public long remainingMs(Player p, String ability) {
        PlayerData d = plugin.data().peek(p.getUniqueId());
        if (d == null) {
            return 0;
        }
        Long end = d.cooldowns.get(ability);
        if (end == null) {
            return 0;
        }
        long rem = end - System.currentTimeMillis();
        if (rem <= 0) {
            d.cooldowns.remove(ability);
            return 0;
        }
        return rem;
    }

    public void startCooldown(Player p, String ability, double seconds) {
        if (seconds <= 0) {
            return;
        }
        plugin.data().get(p.getUniqueId()).cooldowns.put(ability, System.currentTimeMillis() + (long) (seconds * 1000));
        plugin.data().markDirty();
    }

    // ------------------------------------------------------------------ items

    /** The vanilla chain block item (named CHAIN, or IRON_CHAIN in newer versions) is never allowed as base. */
    static boolean isVanillaChain(Material m) {
        return m.name().equals("CHAIN") || m.name().equals("IRON_CHAIN");
    }

    private Material material(String path, Material def) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(path, def.name()));
        if (m == null || m.isAir() || !m.isItem() || isVanillaChain(m)) {
            return def;
        }
        return m;
    }

    private Component noItalic(String mini) {
        return plugin.mm(mini).decoration(TextDecoration.ITALIC, false);
    }

    private ItemStack buildItem(ChainType t, UUID boundOwner, int tier) {
        ItemStack item = new ItemStack(material("settings.base-material", Material.LEAD));
        ItemMeta meta = item.getItemMeta();
        String tierTag = tier >= 2 ? " <gradient:#FFD24A:#FF8A00><bold>II</bold></gradient>" : "";
        meta.displayName(noItalic(t.coloredName() + tierTag));
        meta.setItemModel(t.modelKey(tier));
        meta.setMaxStackSize(1);
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, t.id());
        meta.getPersistentDataContainer().set(tierKey, PersistentDataType.INTEGER, tier);
        if (boundOwner != null) {
            meta.getPersistentDataContainer().set(boundKey, PersistentDataType.STRING, boundOwner.toString());
        }
        List<Component> lore = new ArrayList<>();
        for (String s : ChainInfo.describe(plugin, t, tier)) {
            lore.add(noItalic(s));
        }
        lore.add(Component.empty());
        if (boundOwner != null) {
            lore.add(noItalic("<light_purple>Soulbound <dark_gray>- cannot be dropped or moved"));
            lore.add(noItalic(tier >= 2 ? "<gray>Hold it and right-click for Tier II abilities" : "<gray>Right-click to open the Soul Binding menu"));
        } else {
            lore.add(noItalic("<yellow>Right-click to bind your soul to this chain"));
            lore.add(noItalic("<red>Binding is permanent until you use a Chain Remove"));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** A chain token (from /chains give): right-click to bind. Always Tier I. */
    public ItemStack createItem(ChainType t) {
        return buildItem(t, null, 1);
    }

    /** The soulbound chain item that lives in the owner's inventory. */
    public ItemStack createBoundItem(ChainType t, UUID owner, int tier) {
        return buildItem(t, owner, tier);
    }

    /** Display copy (GUI / animations) of a chain at the given tier - NOT soulbound, no owner tag. */
    public ItemStack createDisplay(ChainType t, int tier) {
        return buildItem(t, null, tier);
    }

    /** The GUI icon for the viewer: tier-aware, with a status line. */
    public ItemStack createIcon(Player viewer, ChainType t) {
        ChainType bound = getBound(viewer);
        boolean isBound = bound == t;
        int tier = isBound ? getTier(viewer) : 1;
        ItemStack item = buildItem(t, null, tier);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>();
        for (String s : ChainInfo.describe(plugin, t, tier)) {
            lore.add(noItalic(s));
        }
        lore.add(Component.empty());
        if (!isEnabled(t)) {
            lore.add(noItalic("<dark_red>Disabled on this server"));
        } else if (isBound) {
            lore.add(noItalic("<light_purple><bold>SOUL BOUND"));
        } else if (bound != null) {
            lore.add(noItalic("<red>You are bound to another chain"));
        } else if (owns(viewer.getUniqueId(), t)) {
            lore.add(noItalic("<yellow>Click to bind your soul"));
        } else {
            lore.add(noItalic("<red>Not owned"));
        }
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(isBound);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack special(Material mat, String legacyName, NamespacedKey model, NamespacedKey idKey, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(LegacyComponentSerializer.legacySection().deserialize(legacyName).decoration(TextDecoration.ITALIC, false));
        meta.setItemModel(model);
        meta.setMaxStackSize(1);
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, UUID.randomUUID().toString());
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(noItalic(s));
        }
        meta.lore(l);
        item.setItemMeta(meta);
        return item;
    }

    /** Chain Remove - every one gets a unique id that is burned when it is used. */
    public ItemStack createRemover() {
        return special(material("settings.remover-material", Material.ECHO_SHARD), "\u00a7cChain Remove",
                NamespacedKey.fromString("elementalchains:chain_remove"), removerKey, List.of(
                        "<gray>Permanently removes the chain your",
                        "<gray>soul is currently bound to.",
                        "",
                        "<red>This cannot be undone.",
                        "<gray>Use a <light_purple>Book of Chain</light_purple><gray> to get a new one.",
                        "",
                        "<yellow>Right-click to use"));
    }

    /** Evolve Soul - Tier I -> Tier II. */
    public ItemStack createEvolve() {
        return special(material("settings.evolve-material", Material.NETHER_STAR), "\u00a76\u00a7lEvolve Soul",
                NamespacedKey.fromString("elementalchains:evolve_soul"), evolveKey, List.of(
                        "<gray>Evolves your bound chain from",
                        "<gold>Tier I</gold><gray> to <gradient:#FFD24A:#FF8A00><bold>Tier II</bold></gradient><gray>.",
                        "",
                        "<gray>Keeps your element and binding.",
                        "<gray>You keep every Tier I ability.",
                        "",
                        "<yellow>Right-click to use"));
    }

    /** Book of Chain - random Tier I chain, bound automatically. */
    public ItemStack createBook() {
        return special(material("settings.book-material", Material.BOOK), "\u00a7d\u00a7lBook of Chain",
                NamespacedKey.fromString("elementalchains:book_of_chain"), bookKey, List.of(
                        "<gray>Opens to reveal a random",
                        "<gray>elemental chain (<white>20%</white> each)",
                        "<gray>and binds it to your soul.",
                        "",
                        "<red>Only works if no chain is bound.",
                        "",
                        "<yellow>Right-click to use"));
    }

    public ChainType getChainType(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        return ChainType.fromString(id);
    }

    public int getItemTier(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 1;
        }
        Integer t = item.getItemMeta().getPersistentDataContainer().get(tierKey, PersistentDataType.INTEGER);
        return t == null ? 1 : t;
    }

    private UUID readUuid(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        String s = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** UUID of the player a soulbound chain item belongs to, or null if it is not a bound item. */
    public UUID getBoundOwner(ItemStack item) {
        return readUuid(item, boundKey);
    }

    public boolean isBoundItem(ItemStack item) {
        return getBoundOwner(item) != null && getChainType(item) != null;
    }

    /** Unique ids of the three special items (identified by plugin tags, never by name). */
    public UUID getRemoverId(ItemStack item) {
        return readUuid(item, removerKey);
    }

    public UUID getEvolveId(ItemStack item) {
        return readUuid(item, evolveKey);
    }

    public UUID getBookId(ItemStack item) {
        return readUuid(item, bookKey);
    }

    public boolean isSpecialItem(ItemStack item) {
        return getRemoverId(item) != null || getEvolveId(item) != null || getBookId(item) != null;
    }

    private boolean hasAnyBoundItem(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (isBoundItem(it)) {
                return true;
            }
        }
        return false;
    }

    /** Removes every soulbound chain item from the player's inventory. */
    public void stripBoundItems(Player p) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isBoundItem(contents[i])) {
                p.getInventory().setItem(i, null);
            }
        }
    }

    public void stripChainItems(Player p) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (getChainType(contents[i]) != null) {
                p.getInventory().setItem(i, null);
            }
        }
    }

    /**
     * Guarantees exactly one soulbound item of the right type AND tier exists in the owner's
     * inventory: re-issues it if missing (death, evolution...) and deletes duplicates, wrong
     * type/tier items and items that belong to somebody else.
     */
    public void ensureBoundItem(Player p) {
        if (p.isDead()) {
            return;
        }
        ChainType bound = getBound(p);
        int tier = getTier(p);
        UUID id = p.getUniqueId();
        ItemStack[] contents = p.getInventory().getContents();
        boolean found = false;
        for (int i = 0; i < contents.length; i++) {
            UUID owner = getBoundOwner(contents[i]);
            if (owner == null || getChainType(contents[i]) == null) {
                continue;
            }
            if (!owner.equals(id) || bound == null || getChainType(contents[i]) != bound
                    || getItemTier(contents[i]) != tier || found) {
                p.getInventory().setItem(i, null);
            } else {
                found = true;
            }
        }
        if (bound != null && !found) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(createBoundItem(bound, id, tier));
            if (!left.isEmpty()) {
                plugin.actionBar(p, "soulbound-no-space");
            }
        }
    }
}
