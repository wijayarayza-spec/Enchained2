package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Healing fire circle with a Magma Cube "core".
 * One circle per owner. It only ever heals its owner. The core is a real (aware-less) Magma Cube so
 * other players can kill it; its looks come from an item-display with the resource-pack model
 * {@code elementalchains:fire_core} (the cube itself is invisible when use-model is true).
 * One shared 5-tick task runs only while at least one circle exists.
 */
public final class FireCircleManager {
    private static final class Circle {
        final UUID owner;
        final World world;
        final Location center;
        final long endMs;
        final double radius;
        final UUID coreId;
        final UUID displayId;
        final double displayYOffset;
        long nextHealMs;
        int run;

        Circle(UUID owner, Location center, long endMs, double radius, UUID coreId, UUID displayId, double yOff) {
            this.owner = owner;
            this.world = center.getWorld();
            this.center = center;
            this.endMs = endMs;
            this.radius = radius;
            this.coreId = coreId;
            this.displayId = displayId;
            this.displayYOffset = yOff;
        }
    }

    private final ElementalChainsPlugin plugin;
    private final NamespacedKey coreKey;
    private final Map<UUID, Circle> circles = new HashMap<>();
    private final Map<UUID, UUID> coreToOwner = new HashMap<>();
    private BukkitTask task;

    public FireCircleManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.coreKey = new NamespacedKey(plugin, "fire_core_owner");
    }

    public boolean has(UUID owner) {
        return circles.containsKey(owner);
    }

    public boolean isCore(Entity e) {
        return e != null && e.getPersistentDataContainer().has(coreKey, PersistentDataType.STRING);
    }

    /** Owner of a core entity, or null. */
    public UUID coreOwner(Entity e) {
        if (e == null) {
            return null;
        }
        String s = e.getPersistentDataContainer().get(coreKey, PersistentDataType.STRING);
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private ItemStack coreItem() {
        ItemStack item = new ItemStack(Material.MAGMA_CREAM);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString("elementalchains:fire_core"));
        item.setItemMeta(meta);
        return item;
    }

    /** Creates the circle + core. Returns false if it could not be created. */
    public boolean create(Player owner) {
        double duration = plugin.num("chains.fire.circle.duration-seconds", 30);
        double radius = Math.max(1.0, plugin.num("chains.fire.circle.radius", 4.0));
        if (duration <= 0) {
            return false;
        }
        remove(owner.getUniqueId());

        Location center = owner.getLocation().clone();
        World w = center.getWorld();
        if (w == null) {
            return false;
        }
        int size = Math.max(1, plugin.getConfig().getInt("chains.fire.circle.core.size", 2));
        double health = Math.max(1.0, plugin.num("chains.fire.circle.core.health", 40.0));
        boolean useModel = plugin.getConfig().getBoolean("chains.fire.circle.core.use-model", true);
        final String ownerId = owner.getUniqueId().toString();

        MagmaCube core = w.spawn(center, MagmaCube.class, c -> {
            c.setSize(size);
            c.setPersistent(false);
            c.setRemoveWhenFarAway(false);
            c.setAware(false);           // no AI: it can neither wander nor attack anyone
            c.setSilent(true);
            c.setCollidable(false);
            c.setGlowing(true);
            c.customName(plugin.mm("<gradient:#FF6A1A:#FFD24A><bold>Fire Core</bold></gradient>"));
            c.setCustomNameVisible(true);
            AttributeInstance max = c.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) {
                max.setBaseValue(health);
            }
            c.setHealth(Math.min(health, max == null ? health : max.getValue()));
            c.getPersistentDataContainer().set(coreKey, PersistentDataType.STRING, ownerId);
            if (useModel) {
                c.setInvisible(true);
            }
        });
        if (!core.isValid()) {
            return false; // spawn cancelled by another plugin / region
        }

        double yOff = 0.255 * size;
        UUID displayId = null;
        if (useModel) {
            float scale = (float) (0.68 * size);
            ItemDisplay display = w.spawn(center.clone().add(0, yOff, 0), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(coreItem());
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(2);
                d.setViewRange(2.0f);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        new Vector3f(scale), new Quaternionf()));
            });
            displayId = display.getUniqueId();
        }

        Circle c = new Circle(owner.getUniqueId(), center, System.currentTimeMillis() + (long) (duration * 1000),
                radius, core.getUniqueId(), displayId, yOff);
        circles.put(owner.getUniqueId(), c);
        coreToOwner.put(core.getUniqueId(), owner.getUniqueId());

        plugin.fx().sounds(center, "chains.fire.sounds");
        plugin.fx().particle(Particle.FLAME, center.clone().add(0, 0.2, 0), 50, radius * 0.4, 0.1, radius * 0.4, 0.06);
        plugin.fx().particle(Particle.LAVA, center.clone().add(0, 0.5, 0), 15, 0.5, 0.3, 0.5, 0.0);
        plugin.actionBar(owner, "fire-circle");
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        }
        return true;
    }

    private void tick() {
        long now = System.currentTimeMillis();
        double spacing = Math.max(0.2, plugin.num("chains.fire.circle.boundary-spacing", 0.5));
        double healAmount = plugin.num("chains.fire.circle.heal-amount", 1.0);
        long healEveryMs = Math.max(1, plugin.getConfig().getInt("chains.fire.circle.heal-interval-ticks", 20)) * 50L;

        Iterator<Circle> it = circles.values().iterator();
        while (it.hasNext()) {
            Circle c = it.next();
            Player owner = Bukkit.getPlayer(c.owner);
            Entity core = Bukkit.getEntity(c.coreId);
            boolean dead = owner == null || !owner.isOnline() || owner.isDead() || now >= c.endMs
                    || plugin.chains().getEquipped(owner) != ChainType.FIRE
                    || core == null || !core.isValid() || core.isDead() || !core.getWorld().equals(c.world);
            if (dead) {
                it.remove();
                discard(c);
                continue;
            }
            c.run++;

            // Keep the core pinned inside its circle (knockback / pushing can never move it out).
            Location cl = core.getLocation();
            double cdx = cl.getX() - c.center.getX();
            double cdz = cl.getZ() - c.center.getZ();
            if (cdx * cdx + cdz * cdz > 0.25 || Math.abs(cl.getY() - c.center.getY()) > 1.5) {
                core.teleport(c.center);
                core.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
            }
            if (c.displayId != null) {
                Entity disp = Bukkit.getEntity(c.displayId);
                if (disp != null && disp.isValid()) {
                    Location dl = c.center.clone().add(0, c.displayYOffset, 0);
                    if (disp.getLocation().distanceSquared(dl) > 0.01) {
                        disp.teleport(dl);
                    }
                }
            }

            // Boundary ring (half the points per run, alternating).
            int points = Math.max(8, (int) Math.ceil(2 * Math.PI * c.radius / spacing));
            Location pl = new Location(c.world, 0, 0, 0);
            for (int i = c.run % 2; i < points; i += 2) {
                double a = 2 * Math.PI * i / points;
                double px = c.center.getX() + Math.cos(a) * c.radius;
                double pz = c.center.getZ() + Math.sin(a) * c.radius;
                pl.setX(px);
                pl.setZ(pz);
                pl.setY(TargetUtil.surfaceY(c.world, px, c.center.getY(), pz) + 0.1);
                plugin.fx().particle(Particle.FLAME, pl, 1, 0.03, 0.08, 0.03, 0.005);
            }
            // Core effects.
            Location top = c.center.clone().add(0, c.displayYOffset * 2 + 0.2, 0);
            plugin.fx().particle(Particle.FLAME, top, 3, 0.25, 0.2, 0.25, 0.02);
            plugin.fx().particle(Particle.LAVA, top, 1, 0.3, 0.2, 0.3, 0.0);
            if (c.run % 4 == 0) {
                plugin.fx().particle(Particle.SMALL_FLAME, c.center.clone().add(0, 0.2, 0), 6, c.radius * 0.35, 0.1, c.radius * 0.35, 0.01);
            }

            // Healing - the owner, and nobody else.
            if (now >= c.nextHealMs) {
                c.nextHealMs = now + healEveryMs;
                if (healAmount > 0 && owner.getWorld().equals(c.world) && !plugin.bleed().isBleeding(owner.getUniqueId())) {
                    double dx = owner.getLocation().getX() - c.center.getX();
                    double dz = owner.getLocation().getZ() - c.center.getZ();
                    double dy = Math.abs(owner.getLocation().getY() - c.center.getY());
                    if (dx * dx + dz * dz <= c.radius * c.radius && dy <= 3.0) {
                        AttributeInstance max = owner.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = max == null ? 20.0 : max.getValue();
                        if (owner.getHealth() < maxHp) {
                            owner.setHealth(Math.min(maxHp, owner.getHealth() + healAmount));
                            plugin.fx().particle(Particle.HEART, owner.getLocation().add(0, 2.0, 0), 2, 0.3, 0.2, 0.3, 0.0);
                        }
                    }
                }
            }
        }
        stopTaskIfIdle();
    }

    private void stopTaskIfIdle() {
        if (circles.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Removes the circle, its core, its display and (when idle) the scheduled task. */
    public void remove(UUID owner) {
        Circle c = circles.remove(owner);
        if (c != null) {
            discard(c);
        }
        stopTaskIfIdle();
    }

    private void discard(Circle c) {
        coreToOwner.remove(c.coreId);
        Entity core = Bukkit.getEntity(c.coreId);
        if (core != null) {
            core.remove();
        }
        if (c.displayId != null) {
            Entity d = Bukkit.getEntity(c.displayId);
            if (d != null) {
                d.remove();
            }
        }
    }

    /** The core was killed (by anyone): the circle ends immediately. */
    public void onCoreDeath(Entity core) {
        UUID owner = coreToOwner.get(core.getUniqueId());
        if (owner == null) {
            owner = coreOwner(core);
        }
        if (owner == null) {
            return;
        }
        boolean had = circles.containsKey(owner);
        remove(owner);
        if (had) {
            Player p = Bukkit.getPlayer(owner);
            if (p != null) {
                plugin.actionBar(p, "fire-core-destroyed");
            }
        }
    }

    public void clearAll() {
        for (Circle c : circles.values()) {
            discard(c);
        }
        circles.clear();
        coreToOwner.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
