package com.elementalchains;

import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** The two F-key abilities: Air "Wind Burst" and Earth "Tremor". */
public final class ActiveAbilities {
    private final ElementalChainsPlugin plugin;

    public ActiveAbilities(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    /** Returns false (and tells the player) if the ability is on cooldown. */
    boolean checkCooldown(Player p, String id, String label) {
        long rem = plugin.chains().remainingMs(p, id);
        if (rem > 0) {
            plugin.actionBar(p, "cooldown", "ability", label,
                    "seconds", String.format(Locale.ROOT, "%.1f", rem / 1000.0));
            return false;
        }
        return true;
    }

    // -------------------------------------------------------------- dispatch

    /** Runs the F-key ability of the given chain. */
    public void use(Player p, ChainType t) {
        switch (t) {
            case LIGHTNING -> lightningBolt(p);
            case FIRE -> fireCircle(p);
            case WATER -> sharkSummon(p);
            case AIR -> windBurst(p);
            case EARTH -> tremor(p);
        }
    }

    // -------------------------------------------------------------- LIGHTNING

    public void lightningBolt(Player owner) {
        if (!checkCooldown(owner, "lightning", "Lightning Bolt")) {
            return;
        }
        plugin.chains().startCooldown(owner, "lightning", plugin.num("chains.lightning.bolt.cooldown-seconds", 65));

        final World w = owner.getWorld();
        final Location eye = owner.getEyeLocation();
        final Vector dir = eye.getDirection().normalize();
        final double speed = Math.max(0.3, plugin.num("chains.lightning.bolt.speed", 1.3));
        final double range = Math.max(1.0, plugin.num("chains.lightning.bolt.max-range", 40.0));
        final double radius = Math.max(0.1, plugin.num("chains.lightning.bolt.hit-radius", 0.45));
        plugin.fx().sounds(eye, "chains.lightning.bolt.cast-sounds");

        new BukkitRunnable() {
            Location pos = eye.clone().add(dir.clone().multiply(0.6));
            double travelled = 0;
            final Set<UUID> hit = new HashSet<>();

            @Override
            public void run() {
                if (!owner.isOnline() || !pos.getWorld().equals(w)) {
                    cancel();
                    return;
                }
                RayTraceResult r = w.rayTrace(pos, dir, speed, FluidCollisionMode.NEVER, true, radius,
                        ent -> ent instanceof LivingEntity le && !hit.contains(le.getUniqueId())
                                && plugin.targets().isValidEnemy(owner, le)); // never the owner
                Location end = (r != null) ? r.getHitPosition().toLocation(w) : pos.clone().add(dir.clone().multiply(speed));
                trail(pos, end);
                if (r != null) {
                    if (r.getHitEntity() instanceof LivingEntity target) {
                        hit.add(target.getUniqueId()); // one hit per target, then the bolt ends
                        impact(owner, target);
                    } else {
                        plugin.fx().particle(Particle.ELECTRIC_SPARK, end, 25, 0.3, 0.3, 0.3, 0.2);
                    }
                    cancel();
                    return;
                }
                pos = end;
                travelled += speed;
                if (travelled >= range) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void trail(Location from, Location to) {
        Vector d = to.toVector().subtract(from.toVector());
        double len = d.length();
        if (len < 0.01) {
            return;
        }
        d.normalize();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (double t = 0; t <= len; t += 0.3) {
            Location l = from.clone().add(d.clone().multiply(t));
            plugin.fx().particle(Particle.ELECTRIC_SPARK, l, 1, 0.1, 0.1, 0.1, 0.0);
            plugin.fx().dust(l, 1, 0.06, Color.fromRGB(110, 215, 255), 1.2f);
            if (r.nextInt(4) == 0) {
                plugin.fx().particle(Particle.END_ROD, l, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }
    }

    private void impact(Player owner, LivingEntity target) {
        Location loc = target.getLocation();
        World w = loc.getWorld();
        if (w == null) {
            return;
        }
        w.strikeLightningEffect(loc); // cosmetic only
        plugin.fx().sounds(loc, "chains.lightning.bolt.sounds");
        Location chest = loc.clone().add(0, target.getHeight() * 0.5, 0);
        plugin.fx().particle(Particle.ELECTRIC_SPARK, chest, 50, 0.5, 0.8, 0.5, 0.3);
        plugin.fx().dust(chest, 30, 0.6, Color.fromRGB(53, 200, 255), 1.5f);
        DamageUtil.trueDamage(target, plugin.num("chains.lightning.bolt.damage", 6.0), owner);
        if (target.isValid() && !target.isDead()) {
            int ticks = (int) Math.round(plugin.num("chains.lightning.bolt.paralyze-seconds", 3.0) * 20);
            plugin.stun().paralyze(target, ticks);
        }
    }

    // ------------------------------------------------------------------- FIRE

    public void fireCircle(Player owner) {
        if (plugin.fireCircles().has(owner.getUniqueId())) {
            plugin.actionBar(owner, "fire-circle-active");
            return;
        }
        if (!checkCooldown(owner, "fire", "Healing Fire Circle")) {
            return;
        }
        if (!plugin.fireCircles().create(owner)) {
            return; // nothing was created -> no cooldown spent
        }
        plugin.chains().startCooldown(owner, "fire", plugin.num("chains.fire.circle.cooldown-seconds", 60));
    }

    // ------------------------------------------------------------------ WATER

    public void sharkSummon(Player owner) {
        if (!checkCooldown(owner, "water", "Shark")) {
            return;
        }
        if (!plugin.sharks().summon(owner)) {
            plugin.actionBar(owner, "no-target"); // nobody nearby -> no cooldown spent
            return;
        }
        plugin.chains().startCooldown(owner, "water", plugin.num("chains.water.shark.cooldown-seconds", 60));
    }

    // ------------------------------------------------------------------- AIR

    public void windBurst(Player owner) {
        if (!checkCooldown(owner, "air", "Wind Burst")) {
            return;
        }
        plugin.chains().startCooldown(owner, "air", plugin.num("chains.air.burst.cooldown-seconds", 60));

        double radius = Math.max(1.0, plugin.num("chains.air.burst.radius", 8.0));
        double strength = plugin.num("chains.air.burst.push-strength", 1.8);
        double vertical = plugin.num("chains.air.burst.push-vertical", 0.5);
        int slowTicks = (int) Math.round(plugin.num("chains.air.burst.slowness-seconds", 3) * 20);
        int slowAmp = Math.max(0, plugin.getConfig().getInt("chains.air.burst.slowness-amplifier", 1));

        Location center = owner.getLocation().add(0, 1.0, 0);
        plugin.fx().sounds(center, "chains.air.burst.sounds");
        plugin.actionBar(owner, "wind-burst");
        playBurstVisual(center, radius);

        for (Entity e : owner.getNearbyEntities(radius, radius, radius)) {
            if (!(e instanceof Player target) || !plugin.targets().isValidEnemy(owner, target)) {
                continue; // also skips the owner
            }
            if (target.getLocation().distanceSquared(owner.getLocation()) > radius * radius) {
                continue;
            }
            Vector dir = target.getLocation().toVector().subtract(owner.getLocation().toVector()).setY(0);
            if (dir.lengthSquared() < 1.0E-4) {
                dir = owner.getLocation().getDirection().setY(0);
            }
            if (dir.lengthSquared() < 1.0E-4) {
                dir = new Vector(1, 0, 0);
            }
            dir.normalize().multiply(strength).setY(vertical);
            target.setVelocity(dir);
            if (slowTicks > 0) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, slowAmp, false, true, true));
            }
            plugin.fx().particle(Particle.CLOUD, target.getLocation().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.05);
        }
    }

    private void playBurstVisual(Location center, double radius) {
        World w = center.getWorld();
        if (w == null) {
            return;
        }
        plugin.fx().particle(Particle.POOF, center, 30, 0.4, 0.4, 0.4, 0.15);
        final int steps = 8;
        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                step++;
                double r = radius * step / steps;
                int n = Math.max(16, (int) (r * 8));
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n;
                    Location l = center.clone().add(Math.cos(a) * r, ((i % 3) - 1) * 0.35, Math.sin(a) * r);
                    plugin.fx().particle(Particle.CLOUD, l, 1, 0.05, 0.05, 0.05, 0.02);
                    if (i % 4 == 0) {
                        plugin.fx().particle(Particle.SWEEP_ATTACK, l, 1, 0, 0, 0, 0);
                    }
                }
                if (step >= steps) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ----------------------------------------------------------------- EARTH

    public void tremor(Player owner) {
        if (!checkCooldown(owner, "earth", "Tremor")) {
            return;
        }
        plugin.chains().startCooldown(owner, "earth", plugin.num("chains.earth.tremor.cooldown-seconds", 65));

        double radius = Math.max(1.0, plugin.num("chains.earth.tremor.radius", 10.0));
        int stunTicks = (int) Math.round(plugin.num("chains.earth.tremor.stun-seconds", 3.0) * 20);

        Location center = owner.getLocation();
        plugin.fx().sounds(center, "chains.earth.tremor.sounds");
        plugin.actionBar(owner, "tremor");
        playTremorVisual(center, radius);

        for (Entity e : owner.getNearbyEntities(radius, radius, radius)) {
            if (!(e instanceof Player target) || !plugin.targets().isValidEnemy(owner, target)) {
                continue; // also skips the owner
            }
            if (target.getLocation().distanceSquared(owner.getLocation()) > radius * radius) {
                continue;
            }
            plugin.stun().stun(target, stunTicks);
            BlockData stone = Material.STONE.createBlockData();
            plugin.fx().particle(Particle.BLOCK, target.getLocation().add(0, 0.2, 0), 40, 0.5, 0.2, 0.5, 0.1, stone);
        }
    }

    private void playTremorVisual(Location center, double radius) {
        World w = center.getWorld();
        if (w == null) {
            return;
        }
        final BlockData stone = Material.STONE.createBlockData();
        final BlockData deepslate = Material.DEEPSLATE.createBlockData();
        final BlockData dirt = Material.COARSE_DIRT.createBlockData();
        final int steps = 12;
        final int rays = 16;
        final double[] jitter = new double[rays];
        for (int i = 0; i < rays; i++) {
            jitter[i] = ThreadLocalRandom.current().nextDouble(-0.12, 0.12);
        }
        plugin.fx().particle(Particle.BLOCK, center.clone().add(0, 0.3, 0), 60, 0.6, 0.2, 0.6, 0.25, stone);
        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                step++;
                double r = radius * step / steps;
                Location l = new Location(w, 0, 0, 0);
                for (int i = 0; i < rays; i++) {
                    double a = 2 * Math.PI * i / rays + jitter[i];
                    // each ray is a crack line from the previous radius to the current one
                    for (double rr = Math.max(0.5, r - radius / steps); rr <= r; rr += 0.6) {
                        double x = center.getX() + Math.cos(a) * rr;
                        double z = center.getZ() + Math.sin(a) * rr;
                        l.setX(x);
                        l.setZ(z);
                        l.setY(TargetUtil.surfaceY(w, x, center.getY(), z) + 0.05);
                        plugin.fx().particle(Particle.BLOCK, l, 2, 0.05, 0.02, 0.05, 0.0, deepslate);
                    }
                    if (i % 2 == step % 2) { // flying debris
                        double x = center.getX() + Math.cos(a) * r;
                        double z = center.getZ() + Math.sin(a) * r;
                        l.setX(x);
                        l.setZ(z);
                        l.setY(TargetUtil.surfaceY(w, x, center.getY(), z) + 0.2);
                        plugin.fx().particle(Particle.BLOCK, l, 6, 0.25, 0.3, 0.25, 0.15, (step % 2 == 0) ? stone : dirt);
                    }
                }
                if (step % 3 == 0) {
                    plugin.fx().particle(Particle.LARGE_SMOKE, center.clone().add(0, 0.3, 0), 6, r * 0.3, 0.1, r * 0.3, 0.01);
                }
                if (step >= steps) {
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
