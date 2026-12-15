package com.elementalchains;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** The /chains GUI: all five chains with their custom models; click to equip. */
public final class ChainGui implements Listener {
    private static final int SIZE = 27;
    private static final int[] SLOTS = {11, 12, 13, 14, 15};
    private static final int INFO_SLOT = 22;

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final ElementalChainsPlugin plugin;
    /** player -> chain they clicked once and must click again to confirm the permanent binding. */
    private final java.util.Map<java.util.UUID, Object[]> pendingBind = new java.util.HashMap<>();

    public ChainGui(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Holder holder = new Holder();
        Inventory inv = Bukkit.createInventory(holder, SIZE,
                plugin.mm("<gradient:#35C8FF:#5FAE3C><bold>Elemental Chains</bold></gradient>"));
        holder.inventory = inv;
        fill(inv, p);
        p.openInventory(inv);
    }

    private void fill(Inventory inv, Player p) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(Component.text(" "));
        pane.setItemMeta(pm);
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, pane);
        }
        ChainType[] types = ChainType.values();
        for (int i = 0; i < types.length; i++) {
            inv.setItem(SLOTS[i], plugin.chains().createIcon(p, types[i]));
        }
        ItemStack info = new ItemStack(Material.KNOWLEDGE_BOOK);
        ItemMeta om = info.getItemMeta();
        om.displayName(plugin.mm("<light_purple>Soul Binding").decoration(TextDecoration.ITALIC, false));
        om.lore(java.util.List.of(
                plugin.mm("<gray>Click a chain to bind your soul to it.").decoration(TextDecoration.ITALIC, false),
                plugin.mm("<gray>You can only be bound to <white>one</white> chain.").decoration(TextDecoration.ITALIC, false),
                plugin.mm("<red>Only a Chain Remove can free you.").decoration(TextDecoration.ITALIC, false),
                plugin.mm("<gray>See <white>/soul</white><gray> for your bound chain.").decoration(TextDecoration.ITALIC, false)));
        info.setItemMeta(om);
        inv.setItem(INFO_SLOT, info);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) {
            return;
        }
        e.setCancelled(true); // nothing can be taken out of, or put into, this menu
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getInventory()) {
            return;
        }
        int slot = e.getSlot();
        ChainType clicked = null;
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] == slot) {
                clicked = ChainType.values()[i];
            }
        }
        if (clicked == null) {
            return;
        }
        boolean ok;
        ChainType bound = plugin.chains().getBound(p);
        int confirmSeconds = plugin.getConfig().getInt("soul.bind-confirm-seconds", 5);
        if (bound == null && confirmSeconds > 0 && plugin.chains().owns(p.getUniqueId(), clicked)
                && plugin.chains().isEnabled(clicked)) {
            // Binding is permanent -> ask for a second click.
            Object[] pend = pendingBind.get(p.getUniqueId());
            long now = System.currentTimeMillis();
            if (pend == null || pend[0] != clicked || now > (Long) pend[1]) {
                pendingBind.put(p.getUniqueId(), new Object[]{clicked, now + confirmSeconds * 1000L});
                plugin.send(p, "bind-confirm", "chain", clicked.coloredName(), "seconds", String.valueOf(confirmSeconds));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
                return;
            }
            pendingBind.remove(p.getUniqueId());
        }
        ok = plugin.chains().equip(p, clicked);
        p.playSound(p.getLocation(), ok ? Sound.BLOCK_AMETHYST_BLOCK_CHIME : Sound.ENTITY_VILLAGER_NO, 0.9f, ok ? 1.2f : 1.0f);
        fill(e.getInventory(), p); // refresh equipped markers
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
