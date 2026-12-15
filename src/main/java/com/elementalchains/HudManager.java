package com.elementalchains;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ability cooldown HUD - the closest vanilla-compatible version: custom resource-pack font glyphs drawn
 * through the ACTION BAR, shifted to the left of the hotbar with negative-advance "space" glyphs.
 * (A normal resource pack cannot position arbitrary HUD elements; exact bottom-left placement would need
 * a client mod, which is NOT part of this project.)
 *
 * Font layout (must match tools/generate_resourcepack.py):
 *   icons: ready U+E000+i, cooldown (darkened) U+E040+i;  digits: U+E080+d
 *   spaces: +2^k = U+E100+k, -2^k = U+E110+k
 */
public final class HudManager {
    /** Icon order - must match ICON_ORDER in the generator. */
    private static final String[] ICONS = {"bolt", "dash", "circle", "fireball", "shark", "bite", "push", "jump",
            "nimbus", "tremor", "drill"};
    private static final int ICON_ADV = 17;   // 16px glyph + 1
    private static final int DIGIT_ADV = 6;   // 5px glyph + 1
    private static final int SLOT_ADV = 19;   // icon + 2px gap
    private static final Key FONT = Key.key("elementalchains", "hud");

    private record Slot(String icon, String cooldownKey, boolean jump) {
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, String> last = new HashMap<>();
    private final Map<UUID, Long> lastSent = new HashMap<>();

    public HudManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public void forget(UUID id) {
        last.remove(id);
        lastSent.remove(id);
    }

    private static int iconIndex(String id) {
        for (int i = 0; i < ICONS.length; i++) {
            if (ICONS[i].equals(id)) {
                return i;
            }
        }
        return 0;
    }

    private static String space(int n) {
        StringBuilder sb = new StringBuilder();
        int base = n >= 0 ? 0xE100 : 0xE110;
        int v = Math.abs(n);
        for (int k = 0; k <= 8; k++) {
            if ((v & (1 << k)) != 0) {
                sb.append((char) (base + k));
            }
        }
        return sb.toString();
    }

    private List<Slot> slotsFor(ChainType t, int tier) {
        List<Slot> l = new ArrayList<>();
        switch (t) {
            case LIGHTNING -> {
                l.add(new Slot("bolt", "lightning", false));
                if (tier >= 2) {
                    l.add(new Slot("dash", "lightning_dash", false));
                }
            }
            case FIRE -> {
                l.add(new Slot("circle", "fire", false));
                if (tier >= 2) {
                    l.add(new Slot("fireball", "fireball", false));
                }
            }
            case WATER -> {
                l.add(new Slot("shark", "water", false));
                if (tier >= 2) {
                    l.add(new Slot("bite", "shark_bite", false));
                }
            }
            case AIR -> {
                l.add(new Slot("jump", null, true));
                l.add(new Slot("push", "air", false));
                if (tier >= 2) {
                    l.add(new Slot("nimbus", "nimbus", false));
                }
            }
            case EARTH -> {
                l.add(new Slot("tremor", "earth", false));
                if (tier >= 2) {
                    l.add(new Slot("drill", "earth_drill", false));
                }
            }
        }
        return l;
    }

    private String build(Player p, ChainType t, int tier) {
        List<Slot> slots = slotsFor(t, tier);
        StringBuilder body = new StringBuilder();
        for (Slot s : slots) {
            int idx = iconIndex(s.icon());
            int digits = -1;
            boolean ready = true;
            if (s.jump()) {
                int left = plugin.doubleJump().jumpsLeft(p);
                ready = left > 0;
                if (plugin.doubleJump().maxJumps(p) > 1) {
                    digits = left; // Tier II: show the jumps left
                }
            } else {
                long ms = plugin.chains().remainingMs(p, s.cooldownKey());
                if (ms > 0) {
                    ready = false;
                    digits = (int) Math.min(999, Math.ceil(ms / 1000.0));
                }
            }
            body.append((char) ((ready ? 0xE000 : 0xE040) + idx));
            int used = ICON_ADV;
            if (digits >= 0) {
                String d = String.valueOf(digits);
                int dw = d.length() * DIGIT_ADV;
                int start = Math.max(0, (16 - (dw - 1)) / 2);
                body.append(space(-ICON_ADV + start));
                for (char ch : d.toCharArray()) {
                    body.append((char) (0xE080 + (ch - '0')));
                }
                used = start + dw;
                // after: position is (start + dw) from the icon's left edge; move to the slot end
                body.append(space(SLOT_ADV - used));
            } else {
                body.append(space(SLOT_ADV - ICON_ADV));
            }
        }
        int block = slots.size() * SLOT_ADV;
        int offset = plugin.getConfig().getInt("hud.offset-px", 100); // distance of the block's right edge left of centre
        body.append(space(2 * offset + block));
        return body.toString();
    }

    /** Runs every few ticks: only players with a bound chain and the HUD enabled are touched. */
    public void tick() {
        if (!plugin.getConfig().getBoolean("hud.enabled", true)) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            ChainType t = plugin.chains().getEquipped(p);
            PlayerData d = plugin.data().peek(id);
            if (t == null || d == null || !d.hudEnabled) {
                if (last.remove(id) != null) {
                    p.sendActionBar(Component.empty());
                }
                continue;
            }
            if (plugin.actionBarBusy(id)) {
                last.remove(id); // another message is showing; redraw afterwards
                continue;
            }
            String s = build(p, t, plugin.chains().getTier(p));
            Long sent = lastSent.get(id);
            if (!s.equals(last.get(id)) || sent == null || now - sent > 1500) {
                p.sendActionBar(Component.text(s, NamedTextColor.WHITE).font(FONT));
                last.put(id, s);
                lastSent.put(id, now);
            }
        }
    }
}
