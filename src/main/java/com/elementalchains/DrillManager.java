package com.elementalchains;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tier II Earth: hold right-click to charge a rotating stone drill (1-3 s = 1-3 hearts), release to fire.
 * Hold/release detection needs no packet library: while the button is held the client keeps sending
 * right-click interactions (about every 4 ticks); when they stop for a few ticks the button was released.
 * (Minecraft only sends these when the main hand holds an item - the soulbound chain counts.)
 */
public final class DrillManager {
    private static final class Charge {
        final Player player;
        final int startTick;
        int lastUseTick;
        final ItemDisplay display;
        final BossBar bar;
        float spin;

        Charge(Player player, int startTick, ItemDisplay display, BossBar bar) {
            this.player = player;
            this.startTick = startTick;
            this.lastUseTick = startTick;
            this.display = display;
            this.bar = bar;
        }
    }

    private static final class Flight {
        BukkitRunnable task;
        ItemDisplay display;
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, Charge> charges = new HashMap<>();
    private final Map<UUID, Flight> flying = new HashMap<>();
    private BukkitTask task;

    public DrillManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isCharging(UUID id) {
        return charges.containsKey(id);
    }

    private ItemStack drillItem() {
        ItemStack item = new ItemStack(Material.IRON_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString("elementalchains:earth_drill"));
        item.setItemMeta(meta);
        return item;
    }

    private boolean flip() {
        return plugin.getConfig().getBoolean("chains.earth.tier2.drill.model-flip", true);
    }

    /** Called for every right-click interaction while the Earth Tier II owner holds the button. */
    public void onHold(Player p) {
        UUID id = p.getUniqueId();
        Charge c = charges.get(id);
        if (c != null) {
            c.lastUseTick = Bukkit.getCurrentTick();
            return;
        }
        if (flying.containsKey(id)) {
            return; // a drill is still travelling
        }
        if (plugin.stun().isStunned(p)) {
            plugin.actionBar(p, "stunned");
            return;
        }
        if (!plugin.abilities().checkCooldown(p, "earth_drill", "Earth Drill")) {
            return;
        }
        ItemDisplay d = p.getWorld().spawn(drillPos(p), ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setItemStack(drillItem());
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTeleportDuration(2);
            e.setViewRange(3.0f);
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.0f), new Quaternionf()));
        });
        BossBar bar = BossBar.bossBar(plugin.mm("<gold>Earth Drill"), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_6);
        p.showBossBar(bar);
        charges.put(id, new Charge(p, Bukkit.getCurrentTick(), d, bar));
        plugin.fx().sounds(p.getLocation(), "chains.earth.tier2.drill.charge-sounds");
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
        }
    }

    private Location drillPos(Player p) {
        Vector dir = p.getEyeLocation().getDirection();
        return p.getEyeLocation().add(dir.clone().multiply(1.9)).subtract(0, 0.35, 0);
    }

    private void tick() {
        int now = Bukkit.getCurrentTick();
        int grace = Math.max(3, plugin.getConfig().getInt("chains.earth.tier2.drill.release-grace-ticks", 7));
        double maxSec = Math.max(1.0, plugin.num("chains.earth.tier2.drill.max-charge-seconds", 3.0));
        Iterator<Charge> it = charges.values().iterator();
        while (it.hasNext()) {
            Charge c = it.next();
            Player p = c.player;
            if (!p.isOnline() || p.isDead() || plugin.stun().isStunned(p) || !plugin.chains().isTier2(p, ChainType.EARTH)
                    || !c.display.isValid()) {
                it.remove();
                discardCharge(c);
                continue;
            }
            if (now - c.lastUseTick > grace) { // button released
                it.remove();
                release(c, Math.min(maxSec, (c.lastUseTick - c.startTick) / 20.0));
                continue;
            }
            double sec = Math.min(maxSec, (now - c.startTick) / 20.0);
            int level = (int) Math.floor(sec);
            c.bar.progress((float) Math.min(1.0, sec / maxSec));
            c.bar.name(plugin.mm(meter(sec, level, maxSec)));
            c.bar.color(level >= 3 ? BossBar.Color.RED : level == 2 ? BossBar.Color.YELLOW : BossBar.Color.GREEN);

            // Spinning drill in front of the player.
            Vector dir = p.getEyeLocation().getDirection();
            c.spin += 0.9f;
            Quaternionf q = Orient.aim(dir, flip()).mul(new Quaternionf().rotateZ(c.spin));
            float scale = (float) (0.9 + 0.35 * sec);
            c.display.teleport(drillPos(p));
            c.display.setInterpolationDelay(0);
            c.display.setInterpolationDuration(2);
            c.display.setTransformation(new Transformation(new Vector3f(), q, new Vector3f(scale), new Quaternionf()));
            Location pos = c.display.getLocation();
            BlockData stone = Material.STONE.createBlockData();
            plugin.fx().particle(Particle.BLOCK, pos, 4, 0.35, 0.35, 0.35, 0.05, stone);
            plugin.fx().particle(Particle.CAMPFIRE_COSY_SMOKE, p.getLocation().add(0, 0.1, 0), 1, 0.5, 0.05, 0.5, 0.01);
            if ((now - c.startTick) % 10 == 0) {
                p.getWorld().playSound(pos, "block.grindstone.use", 0.8f, (float) (0.6 + sec * 0.25));
            }
        }
        if (charges.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private String meter(double sec, int level, double maxSec) {
        StringBuilder sb = new StringBuilder("<gold><bold>Earth Drill</bold> <dark_gray>[");
        int segs = (int) Math.round(maxSec);
        for (int i = 1; i <= segs; i++) {
            sb.append(i <= level ? "<green>\u25A0" : "<gray>\u25A1");
        }
        sb.append("<dark_gray>] ");
        if (level < 1) {
            sb.append("<gray>keep holding...");
        } else {
            sb.append("<white>").append(level).append(level == 1 ? " heart" : " hearts");
        }
        return sb.toString();
    }

    private void discardCharge(Charge c) {
        c.player.hideBossBar(c.bar);
        if (c.display.isValid()) {
            c.display.remove();
        }
    }

    private void release(Charge c, double seconds) {
        Player p = c.player;
        p.hideBossBar(c.bar);
        int level = (int) Math.floor(seconds);
        if (level < 1) { // released too early: nothing is fired, no cooldown spent
            if (c.display.isValid()) {
                c.display.remove();
            }
            plugin.actionBar(p, "drill-short");
            return;
        }
        level = Math.min(3, level);
        final double damage = level * plugin.num("chains.earth.tier2.drill.damage-per-second", 2.0);
        plugin.chains().startCooldown(p, "earth_drill", plugin.num("chains.earth.tier2.drill.cooldown-seconds", 30));
        launch(p, c.display, damage, level);
    }

    private void launch(Player p, ItemDisplay display, double damage, int level) {
        UUID id = p.getUniqueId();
        World w = p.getWorld();
        final Vector dir = p.getEyeLocation().getDirection().normalize();
        final double speed = Math.max(0.3, plugin.num("chains.earth.tier2.drill.speed", 1.2));
        final double range = Math.max(3.0, plugin.num("chains.earth.tier2.drill.max-range", 30.0));
        final double radius = Math.max(0.3, plugin.num("chains.earth.tier2.drill.hit-radius", 1.0));
        plugin.fx().sounds(display.getLocation(), "chains.earth.tier2.drill.launch-sounds");

        Flight f = new Flight();
        f.display = display;
        flying.put(id, f);
        f.task = new BukkitRunnable() {
            final Location pos = display.getLocation().clone();
            final Set<UUID> hit = new HashSet<>();
            double travelled = 0;
            float spin = 0;

            @Override
            public void run() {
                if (!display.isValid() || !p.isOnline()) {
                    end();
                    return;
                }
                RayTraceResult block = w.rayTraceBlocks(pos, dir, speed, FluidCollisionMode.NEVER, true);
                double reach = block != null ? block.getHitPosition().distance(pos.toVector()) : speed;
                Location next = pos.clone().add(dir.clone().multiply(reach));
                BoundingBox sweep = BoundingBox.of(pos, next).expand(radius);
                for (Entity e : w.getNearbyEntities(sweep)) { // pierces: each enemy is hit ONCE
                    if (!(e instanceof LivingEntity le) || hit.contains(le.getUniqueId())
                            || !plugin.targets().isValidEnemy(p, le)) {
                        continue;
                    }
                    hit.add(le.getUniqueId());
                    DamageUtil.trueDamage(le, damage, p);
                    Location hl = le.getLocation().add(0, le.getHeight() * 0.5, 0);
                    plugin.fx().particle(Particle.BLOCK, hl, 40, 0.4, 0.5, 0.4, 0.2, Material.STONE.createBlockData());
                    plugin.fx().sounds(hl, "chains.earth.tier2.drill.hit-sounds");
                }
                pos.add(dir.clone().multiply(reach));
                travelled += reach;
                spin += 1.2f;
                display.teleport(pos);
                display.setInterpolationDelay(0);
                display.setInterpolationDuration(1);
                display.setTransformation(new Transformation(new Vector3f(), Orient.aim(dir, flip()).mul(new Quaternionf().rotateZ(spin)),
                        new Vector3f((float) (0.9 + 0.35 * level)), new Quaternionf()));
                plugin.fx().particle(Particle.BLOCK, pos, 5, 0.3, 0.3, 0.3, 0.05, Material.STONE.createBlockData());
                plugin.fx().particle(Particle.CAMPFIRE_COSY_SMOKE, pos, 1, 0.2, 0.2, 0.2, 0.01);
                if (block != null || travelled >= range) {
                    plugin.fx().particle(Particle.BLOCK, pos, 60, 0.7, 0.7, 0.7, 0.25, Material.DEEPSLATE.createBlockData());
                    plugin.fx().particle(Particle.LARGE_SMOKE, pos, 12, 0.5, 0.4, 0.5, 0.02);
                    plugin.fx().sounds(pos, "chains.earth.tier2.drill.impact-sounds");
                    end();
                }
            }

            private void end() {
                flying.remove(id);
                if (display.isValid()) {
                    display.remove();
                }
                cancel();
            }
        };
        f.task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Cancels a charge and any in-flight drill of the player (death, quit, unbind). */
    public void remove(UUID id) {
        Charge c = charges.remove(id);
        if (c != null) {
            discardCharge(c);
        }
        Flight f = flying.remove(id);
        if (f != null) {
            if (f.task != null) {
                f.task.cancel();
            }
            if (f.display.isValid()) {
                f.display.remove();
            }
        }
        if (charges.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void clearAll() {
        for (UUID id : new ArrayList<>(charges.keySet())) {
            remove(id);
        }
        for (UUID id : new ArrayList<>(flying.keySet())) {
            remove(id);
        }
    }
}
