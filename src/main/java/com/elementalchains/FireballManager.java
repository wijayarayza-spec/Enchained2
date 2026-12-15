package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Tier II Fire: right-click once to summon a fireball above your head, right-click again to launch it
 * where your crosshair points. The explosion is purely visual + exact damage: it never breaks blocks
 * and never hurts the owner. One fireball per owner; cooldown starts when it is launched.
 */
public final class FireballManager {
    private static final class Ball {
        final ItemDisplay display;
        final long summonedMs;
        final int summonTick;
        int bob;

        Ball(ItemDisplay display, long summonedMs, int summonTick) {
            this.display = display;
            this.summonedMs = summonedMs;
            this.summonTick = summonTick;
        }
    }

    private static final class Flight {
        BukkitRunnable task;
        ItemDisplay display;
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, Ball> hovering = new HashMap<>();
    private final Map<UUID, Flight> flying = new HashMap<>();
    private BukkitTask task;

    public FireballManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isHovering(UUID id) {
        return hovering.containsKey(id);
    }

    private ItemStack ballItem() {
        ItemStack item = new ItemStack(Material.FIRE_CHARGE);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString("elementalchains:fireball"));
        item.setItemMeta(meta);
        return item;
    }

    private ItemDisplay spawnDisplay(Location at, float scale) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(ballItem());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setViewRange(3.0f);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
    }

    /** First right-click summons, second right-click launches. */
    public void use(Player p) {
        UUID id = p.getUniqueId();
        Ball ball = hovering.get(id);
        if (ball != null) {
            int minDelay = Math.max(0, plugin.getConfig().getInt("chains.fire.tier2.fireball.min-launch-delay-ticks", 10));
            if (Bukkit.getCurrentTick() - ball.summonTick >= minDelay) { // ignores the repeat of a held click
                launch(p, ball);
            }
            return;
        }
        if (flying.containsKey(id)) {
            plugin.actionBar(p, "fireball-flying");
            return;
        }
        if (plugin.stun().isStunned(p)) {
            plugin.actionBar(p, "stunned");
            return;
        }
        if (!plugin.abilities().checkCooldown(p, "fireball", "Fireball")) {
            return;
        }
        float scale = (float) Math.max(0.5, plugin.num("chains.fire.tier2.fireball.scale", 1.8));
        Location at = p.getLocation().add(0, 2.7, 0);
        ItemDisplay d = spawnDisplay(at, scale);
        hovering.put(id, new Ball(d, System.currentTimeMillis(), Bukkit.getCurrentTick()));
        plugin.fx().sounds(at, "chains.fire.tier2.fireball.summon-sounds");
        plugin.actionBar(p, "fireball-summoned");
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        long timeoutMs = (long) (plugin.num("chains.fire.tier2.fireball.timeout-seconds", 30.0) * 1000);
        Iterator<Map.Entry<UUID, Ball>> it = hovering.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Ball> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            Ball b = e.getValue();
            boolean bad = p == null || !p.isOnline() || p.isDead() || !b.display.isValid()
                    || !plugin.chains().isTier2(p, ChainType.FIRE) || (timeoutMs > 0 && now - b.summonedMs > timeoutMs);
            if (bad) {
                it.remove();
                if (b.display.isValid()) {
                    plugin.fx().particle(Particle.SMOKE, b.display.getLocation(), 20, 0.3, 0.3, 0.3, 0.02);
                    b.display.remove();
                }
                continue;
            }
            b.bob++;
            Location pos = p.getLocation().add(0, 2.7 + Math.sin(b.bob * 0.35) * 0.12, 0);
            b.display.teleport(pos);
            plugin.fx().particle(Particle.FLAME, pos, 4, 0.35, 0.35, 0.35, 0.01);
            plugin.fx().particle(Particle.SMALL_FLAME, pos, 3, 0.45, 0.45, 0.45, 0.0);
            if (b.bob % 3 == 0) {
                plugin.fx().particle(Particle.LARGE_SMOKE, pos.clone().add(0, 0.4, 0), 1, 0.2, 0.2, 0.2, 0.01);
                plugin.fx().particle(Particle.LAVA, pos, 1, 0.3, 0.3, 0.3, 0.0);
            }
        }
        if (hovering.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void launch(Player p, Ball ball) {
        UUID id = p.getUniqueId();
        hovering.remove(id);
        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        Vector eyeDir = eye.getDirection().normalize();
        double range = Math.max(5.0, plugin.num("chains.fire.tier2.fireball.max-range", 60.0));
        // Aim exactly where the crosshair points.
        RayTraceResult aim = w.rayTrace(eye, eyeDir, range, FluidCollisionMode.NEVER, true, 0.3,
                ent -> ent instanceof LivingEntity le && plugin.targets().isValidEnemy(p, le));
        Vector targetPoint = aim != null ? aim.getHitPosition() : eye.toVector().add(eyeDir.clone().multiply(range));
        Location start = ball.display.getLocation();
        Vector dir = targetPoint.clone().subtract(start.toVector());
        if (dir.lengthSquared() < 1.0) {
            dir = eyeDir.clone();
        }
        final Vector vel = dir.normalize().multiply(Math.max(0.3, plugin.num("chains.fire.tier2.fireball.speed", 1.1)));

        plugin.chains().startCooldown(p, "fireball", plugin.num("chains.fire.tier2.fireball.cooldown-seconds", 120)); // starts on fire
        plugin.fx().sounds(start, "chains.fire.tier2.fireball.launch-sounds");

        Flight f = new Flight();
        f.display = ball.display;
        flying.put(id, f);
        final double speed = vel.length();
        final double maxTravel = range;
        f.task = new BukkitRunnable() {
            final Location pos = start.clone();
            double travelled = 0;

            @Override
            public void run() {
                if (!f.display.isValid() || !p.isOnline() || p.isDead()) {
                    end();
                    return;
                }
                RayTraceResult r = w.rayTrace(pos, vel.clone().normalize(), speed, FluidCollisionMode.NEVER, true, 0.45,
                        ent -> ent instanceof LivingEntity le && plugin.targets().isValidEnemy(p, le)); // never the owner
                if (r != null) {
                    explode(p, r.getHitPosition().toLocation(w));
                    end();
                    return;
                }
                pos.add(vel);
                travelled += speed;
                f.display.teleport(pos);
                plugin.fx().particle(Particle.FLAME, pos, 6, 0.25, 0.25, 0.25, 0.02);
                plugin.fx().particle(Particle.LARGE_SMOKE, pos, 2, 0.2, 0.2, 0.2, 0.01);
                plugin.fx().particle(Particle.LAVA, pos, 1, 0.2, 0.2, 0.2, 0.0);
                if (travelled >= maxTravel) {
                    explode(p, pos.clone());
                    end();
                }
            }

            private void end() {
                flying.remove(id);
                if (f.display.isValid()) {
                    f.display.remove();
                }
                cancel();
            }
        };
        f.task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Damage + visuals only - NO block damage, owner never affected. */
    private void explode(Player owner, Location c) {
        World w = c.getWorld();
        if (w == null) {
            return;
        }
        double r = Math.max(1.0, plugin.num("chains.fire.tier2.fireball.explosion-radius", 4.0));
        double dmg = plugin.num("chains.fire.tier2.fireball.damage", 7.0);
        double kb = plugin.num("chains.fire.tier2.fireball.knockback", 0.5);
        for (Entity e : w.getNearbyEntities(c, r, r, r)) {
            if (!(e instanceof LivingEntity le) || !plugin.targets().isValidEnemy(owner, le)) {
                continue; // skips the owner, pets, teammates, cores...
            }
            Location el = le.getLocation().add(0, le.getHeight() * 0.5, 0);
            if (el.distanceSquared(c) > r * r) {
                continue;
            }
            DamageUtil.trueDamage(le, dmg, owner);
            if (kb > 0 && le.isValid() && !le.isDead()) {
                Vector away = el.toVector().subtract(c.toVector());
                away.setY(Math.max(0.0, away.getY()));
                if (away.lengthSquared() > 1.0E-4) {
                    le.setVelocity(le.getVelocity().add(away.normalize().multiply(kb).setY(0.3)));
                }
            }
        }
        plugin.fx().particle(Particle.EXPLOSION, c, 3, 1.2, 0.8, 1.2, 0.0);
        plugin.fx().particle(Particle.FLAME, c, 120, r * 0.35, r * 0.25, r * 0.35, 0.15);
        plugin.fx().particle(Particle.LARGE_SMOKE, c, 60, r * 0.3, r * 0.25, r * 0.3, 0.05);
        plugin.fx().particle(Particle.LAVA, c, 25, r * 0.3, 0.3, r * 0.3, 0.0);
        plugin.fx().sounds(c, "chains.fire.tier2.fireball.explosion-sounds");
    }

    /** Removes the hovering and in-flight fireball of an owner (death, quit, unbind...). */
    public void remove(UUID id) {
        Ball b = hovering.remove(id);
        if (b != null && b.display.isValid()) {
            b.display.remove();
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
        if (hovering.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void clearAll() {
        for (UUID id : new java.util.ArrayList<>(hovering.keySet())) {
            remove(id);
        }
        for (UUID id : new java.util.ArrayList<>(flying.keySet())) {
            remove(id);
        }
    }
}
