package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /chains [give|remove|reload|info|equip|unequip] */
public final class ChainsCommand implements CommandExecutor, TabCompleter {
    private static final String USE = "elementalchains.use";
    private static final String ADMIN = "elementalchains.admin";

    private final ElementalChainsPlugin plugin;

    public ChainsCommand(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("soul")) {
            if (!(s instanceof Player p)) {
                plugin.send(s, "player-only");
            } else if (!p.hasPermission(USE)) {
                plugin.send(s, "no-permission");
            } else {
                plugin.soul().openSoul(p);
            }
            return true;
        }
        if (a.length == 0) {
            if (!(s instanceof Player p)) {
                plugin.send(s, "player-only");
                return true;
            }
            if (!p.hasPermission(USE)) {
                plugin.send(s, "no-permission");
                return true;
            }
            plugin.gui().open(p);
            return true;
        }
        try {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "give" -> give(s, a);
                case "remove" -> remove(s, a);
                case "reload" -> reload(s);
                case "info" -> info(s);
                case "equip" -> equip(s, a);
                case "unequip" -> unequip(s);
                case "hud" -> hud(s, a);
                case "tier" -> tier(s, a);
                default -> usage(s, "/" + label + " [give|remove|reload|info|equip|hud|tier]");
            }
        } catch (RuntimeException ex) {
            s.sendMessage(plugin.mm("<red>An internal error occurred while running that command. See the console."));
            plugin.getLogger().severe("Error running /chains " + String.join(" ", a) + ": " + ex);
            ex.printStackTrace();
        }
        return true;
    }

    private void usage(CommandSender s, String usage) {
        plugin.send(s, "usage", "usage", usage);
    }

    private boolean requireAdmin(CommandSender s) {
        if (!s.hasPermission(ADMIN)) {
            plugin.send(s, "no-permission");
            return false;
        }
        return true;
    }

    private void give(CommandSender s, String[] a) {
        if (!requireAdmin(s)) {
            return;
        }
        Player target;
        String chainArg;
        if (a.length == 2 && s instanceof Player self) {
            target = self;
            chainArg = a[1];
        } else if (a.length >= 3) {
            target = Bukkit.getPlayerExact(a[1]);
            chainArg = a[2];
            if (target == null) {
                plugin.send(s, "player-not-found", "player", a[1]);
                return;
            }
        } else {
            usage(s, "/chains give <player> <lightning|fire|water|air|earth|remover|evolve|book>");
            return;
        }
        if (chainArg.equalsIgnoreCase("remover") || chainArg.equalsIgnoreCase("evolve") || chainArg.equalsIgnoreCase("book")) {
            boolean evolve = chainArg.equalsIgnoreCase("evolve");
            boolean book = chainArg.equalsIgnoreCase("book");
            ItemStack special = evolve ? plugin.chains().createEvolve() : book ? plugin.chains().createBook() : plugin.chains().createRemover();
            String label = evolve ? "Evolve Soul" : book ? "Book of Chain" : "Chain Remove";
            Map<Integer, ItemStack> left = target.getInventory().addItem(special);
            for (ItemStack rest : left.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), rest);
            }
            plugin.send(s, "item-given", "item", label, "player", target.getName());
            if (!target.equals(s)) {
                plugin.send(target, "item-received", "item", label);
            }
            plugin.getLogger().info(s.getName() + " gave a " + label + " to " + target.getName());
            return;
        }
        ChainType type = ChainType.fromString(chainArg);
        if (type == null) {
            plugin.send(s, "unknown-chain", "chain", chainArg);
            return;
        }
        plugin.chains().grant(target.getUniqueId(), type);
        boolean willBind = plugin.getConfig().getBoolean("settings.auto-equip-first-chain", true)
                && plugin.chains().getBound(target) == null;
        if (!willBind && plugin.getConfig().getBoolean("settings.give-item", true)) {
            Map<Integer, ItemStack> left = target.getInventory().addItem(plugin.chains().createItem(type));
            for (ItemStack rest : left.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), rest);
            }
        }
        plugin.send(s, "given", "chain", type.coloredName(), "player", target.getName());
        if (!target.equals(s)) {
            plugin.send(target, "received", "chain", type.coloredName());
        }
        if (willBind) {
            plugin.chains().equip(target, type);
        }
        plugin.getLogger().info(s.getName() + " gave the " + type.displayName() + " to " + target.getName());
    }

    private void remove(CommandSender s, String[] a) {
        if (!requireAdmin(s)) {
            return;
        }
        Player target;
        if (a.length >= 2) {
            target = Bukkit.getPlayerExact(a[1]);
            if (target == null) {
                plugin.send(s, "player-not-found", "player", a[1]);
                return;
            }
        } else if (s instanceof Player self) {
            target = self;
        } else {
            usage(s, "/chains remove <player>");
            return;
        }
        plugin.chains().revokeAll(target);
        plugin.send(s, "removed", "player", target.getName());
        if (!target.equals(s)) {
            plugin.send(target, "removed-self");
        }
        plugin.getLogger().info(s.getName() + " removed all chains from " + target.getName());
    }

    private void reload(CommandSender s) {
        if (!requireAdmin(s)) {
            return;
        }
        int warnings = plugin.reloadAll();
        if (warnings == 0) {
            plugin.send(s, "reloaded");
        } else {
            plugin.send(s, "reload-warnings", "count", String.valueOf(warnings));
        }
        plugin.getLogger().info("Configuration reloaded by " + s.getName() + " (" + warnings + " warning(s)).");
    }

    private void hud(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            plugin.send(s, "player-only");
            return;
        }
        PlayerData d = plugin.data().get(p.getUniqueId());
        boolean on = a.length >= 2 ? a[1].equalsIgnoreCase("on") : !d.hudEnabled;
        d.hudEnabled = on;
        plugin.data().markDirty();
        plugin.send(p, on ? "hud-on" : "hud-off");
    }

    /** Admin: /chains tier <player> <1|2> - set the tier of a player's bound chain (testing / events). */
    private void tier(CommandSender s, String[] a) {
        if (!requireAdmin(s)) {
            return;
        }
        if (a.length < 3) {
            usage(s, "/chains tier <player> <1|2>");
            return;
        }
        Player target = Bukkit.getPlayerExact(a[1]);
        if (target == null) {
            plugin.send(s, "player-not-found", "player", a[1]);
            return;
        }
        int tier = a[2].equals("2") ? 2 : a[2].equals("1") ? 1 : 0;
        PlayerData d = plugin.data().get(target.getUniqueId());
        if (tier == 0 || d.equipped == null) {
            plugin.send(s, tier == 0 ? "usage" : "tier-none", "usage", "/chains tier <player> <1|2>", "player", target.getName());
            return;
        }
        ChainType t = d.equipped;
        if (tier == 1 && d.tier == 2) {
            plugin.tier2().cleanup(target);
            plugin.chains().removePassive(target, t);
        }
        d.tier = tier;
        plugin.data().markDirty();
        plugin.chains().refresh(target);
        plugin.send(s, "tier-set", "player", target.getName(), "tier", String.valueOf(tier));
        plugin.getLogger().info(s.getName() + " set the tier of " + target.getName() + " to " + tier);
    }

    private void info(CommandSender s) {
        if (!s.hasPermission(USE)) {
            plugin.send(s, "no-permission");
            return;
        }
        s.sendMessage(plugin.mm(plugin.getConfig().getString("messages.info-header", "")));
        for (ChainType t : ChainType.values()) {
            s.sendMessage(plugin.mm(""));
            s.sendMessage(plugin.mm(t.coloredName()));
            for (String line : ChainInfo.describe(plugin, t, 2)) {
                s.sendMessage(plugin.mm(line));
            }
        }
    }

    private void equip(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            plugin.send(s, "player-only");
            return;
        }
        if (!p.hasPermission(USE)) {
            plugin.send(s, "no-permission");
            return;
        }
        if (a.length < 2) {
            usage(s, "/chains equip <lightning|fire|water|air|earth>");
            return;
        }
        ChainType t = ChainType.fromString(a[1]);
        if (t == null) {
            plugin.send(s, "unknown-chain", "chain", a[1]);
            return;
        }
        plugin.chains().equip(p, t);
    }

    private void unequip(CommandSender s) {
        if (!(s instanceof Player p)) {
            plugin.send(s, "player-only");
            return;
        }
        plugin.send(p, "no-unequip");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            List<String> subs = new ArrayList<>(List.of("info", "equip", "hud"));
            if (s.hasPermission(ADMIN)) {
                subs.addAll(List.of("give", "remove", "reload", "tier"));
            }
            addMatches(out, subs, a[0]);
        } else if (a.length == 2) {
            String sub = a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("equip")) {
                addMatches(out, chainIds(), a[1]);
            } else if (sub.equals("hud")) {
                addMatches(out, List.of("on", "off"), a[1]);
            } else if (s.hasPermission(ADMIN) && (sub.equals("give") || sub.equals("remove") || sub.equals("tier"))) {
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    names.add(p.getName());
                }
                if (sub.equals("give")) {
                    names.addAll(chainIds());
                    names.addAll(List.of("remover", "evolve", "book"));
                }
                addMatches(out, names, a[1]);
            }
        } else if (a.length == 3 && s.hasPermission(ADMIN) && a[0].equalsIgnoreCase("tier")) {
            addMatches(out, List.of("1", "2"), a[2]);
        } else if (a.length == 3 && s.hasPermission(ADMIN) && a[0].equalsIgnoreCase("give")) {
            List<String> opts = new ArrayList<>(chainIds());
            opts.addAll(List.of("remover", "evolve", "book"));
            addMatches(out, opts, a[2]);
        }
        return out;
    }

    private List<String> chainIds() {
        List<String> ids = new ArrayList<>();
        for (ChainType t : ChainType.values()) {
            ids.add(t.id());
        }
        return ids;
    }

    private void addMatches(List<String> out, List<String> options, String typed) {
        String t = typed.toLowerCase(Locale.ROOT);
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(t)) {
                out.add(o);
            }
        }
    }
}
