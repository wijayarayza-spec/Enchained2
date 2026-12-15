package com.elementalchains;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Right-click handling for plugin items (always recognised by their plugin tags, never by name):
 *  - Chain Remove / Evolve Soul / Book of Chain -> their menus
 *  - bound chain item  -> /soul (Tier I) - Tier II uses right-click for abilities instead
 *  - chain token       -> binds the soul to that chain (token is consumed)
 */
public final class ItemListener implements Listener {
    private final ElementalChainsPlugin plugin;

    public ItemListener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isPluginItem(ItemStack i) {
        return plugin.chains().getChainType(i) != null || plugin.chains().isSpecialItem(i);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (item == null || !isPluginItem(item)) {
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return; // left clicks behave normally
        }
        Player p = e.getPlayer();
        UUID boundOwner = plugin.chains().getBoundOwner(item);
        // A Tier II owner holding their bound chain uses right-click for abilities (Tier2Listener).
        if (boundOwner != null && boundOwner.equals(p.getUniqueId()) && plugin.chains().getTier(p) >= 2
                && e.getHand() == EquipmentSlot.HAND && e.isCancelled()) {
            return;
        }
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setCancelled(true);

        if (!p.hasPermission("elementalchains.use")) {
            plugin.send(p, "no-permission");
            return;
        }
        // If both hands hold a plugin item, only react to the main-hand event.
        if (e.getHand() == EquipmentSlot.OFF_HAND && isPluginItem(p.getInventory().getItemInMainHand())) {
            return;
        }

        UUID removerId = plugin.chains().getRemoverId(item);
        if (removerId != null) {
            plugin.soul().startRemove(p, removerId);
            return;
        }
        UUID evolveId = plugin.chains().getEvolveId(item);
        if (evolveId != null) {
            plugin.specials().startEvolve(p, evolveId);
            return;
        }
        UUID bookId = plugin.chains().getBookId(item);
        if (bookId != null) {
            plugin.specials().useBook(p, bookId);
            return;
        }
        ChainType type = plugin.chains().getChainType(item);
        if (type == null) {
            return;
        }
        if (boundOwner != null) {
            if (boundOwner.equals(p.getUniqueId()) && plugin.chains().getTier(p) < 2) {
                plugin.soul().openSoul(p);
            }
            return;
        }
        // A chain token: holding one proves ownership; using it binds the soul.
        ChainType before = plugin.chains().getBound(p);
        if (!plugin.chains().owns(p.getUniqueId(), type) && before == null) {
            plugin.chains().grant(p.getUniqueId(), type);
        }
        boolean ok = plugin.chains().equip(p, type);
        if (ok && before == null) {
            EquipmentSlot hand = e.getHand() == null ? EquipmentSlot.HAND : e.getHand();
            ItemStack inHand = p.getInventory().getItem(hand);
            if (plugin.chains().getChainType(inHand) == type && plugin.chains().getBoundOwner(inHand) == null) {
                if (inHand.getAmount() > 1) {
                    inHand.setAmount(inHand.getAmount() - 1);
                    p.getInventory().setItem(hand, inHand);
                } else {
                    p.getInventory().setItem(hand, null);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        ItemStack inHand = e.getHand() == EquipmentSlot.HAND ? p.getInventory().getItemInMainHand() : p.getInventory().getItemInOffHand();
        if (isPluginItem(inHand)) {
            e.setCancelled(true); // never leash / frame / trade with plugin items
        }
    }
}
