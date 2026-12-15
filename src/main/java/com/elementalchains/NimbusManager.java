package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Tier II Air: a rideable Nimbus cloud. It is a real Happy Ghast (Minecraft 1.21.6+) - the only way to get
 * vanilla Happy-Ghast flight controls - made invisible and overlaid with a custom cloud model.
 * Only the owner can ride/steer it, one per owner, it despawns 10 s after the last rider got off, and
 * enemy players it touches get Levitation + Nausea (once per application).
 */
public final class NimbusManager {
    private static final class Nimbus {
        final UUID owner;
        final UUID ghost;
        final UUID display;
        long emptySince;

        Nimbus(UUID owner, UUID ghost, UUID display) {
            this.owner = owner;
            this.ghost = ghost;
            this.display = display;
        }
    }

    private final ElementalChainsPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Nimbus> byOwner = new HashMap<>();
    private final Map<UUID, Long> cloudyUntil = new HashMap<>();
    private BukkitTask task;
    private int run;

    public NimbusManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "nimbus_owner");
    }

    public boolean has(UUID owner) {
        return byOwner.containsKey(owner);
    }

    /** Owner of a nimbus entity, or null if the entity is not a nimbus. */
    public UUID ownerOf(Entity e) {
        if (e == null) {
            return null;
        }
        String s = e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private ItemStack cloudItem() {
        ItemStack item = new ItemStack(Material.WHITE_WOOL);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString("elementalchains:nimbus"));
        item.setItemMeta(meta);
        return item;
    }

    private void scaleAttribute(LivingEntity e, Attribute attr, double multiplier) {
        AttributeInstance a = e.getAttribute(attr);
        if (a != null) {
            a.setBaseValue(a.getBaseValue() * multiplier);
        }
    }

    public void summon(Player p) {
        UUID id = p.getUniqueId();
        if (byOwner.containsKey(id)) {
            plugin.actionBar(p, "nimbus-active"); // only ONE per owner
            return;
        }
        if (plugin.stun().isStunned(p)) {
            plugin.actionBar(p, "stunned");
            return;
        }
        if (!plugin.abilities().checkCooldown(p, "nimbus", "Nimbus Cloud")) {
            return;
        }
        EntityType ghastType = Registry.ENTITY_TYPE.get(NamespacedKey.minecraft("happy_ghast"));
        if (ghastType == null) {
            plugin.actionBar(p, "nimbus-unsupported");
            return;
        }
        World w = p.getWorld();
        Location at = p.getLocation().add(0, 1.0, 0);
        Entity spawned = w.spawnEntity(at, ghastType);
        if (!(spawned instanceof LivingEntity ghost) || !ghost.isValid()) {
            spawned.remove();
            plugin.actionBar(p, "nimbus-unsupported");
            return;
        }
        boolean useModel = plugin.getConfig().getBoolean("chains.air.tier2.nimbus.use-model", true);
        double scale = Math.max(0.3, plugin.num("chains.air.tier2.nimbus.scale", 0.6));
        double speedMul = Math.max(0.1, plugin.num("chains.air.tier2.nimbus.speed-multiplier", 2.0));
        ghost.setPersistent(false);
        ghost.setRemoveWhenFarAway(false);
        ghost.setInvulnerable(true);
        ghost.setSilent(true);
        ghost.getPersistentDataContainer().set(key, PersistentDataType.STRING, id.toString());
        if (useModel) {
            ghost.setInvisible(true);
        }
        scaleAttribute(ghost, Attribute.FLYING_SPEED, speedMul);   // 2x a normal Happy Ghast
        scaleAttribute(ghost, Attribute.MOVEMENT_SPEED, speedMul);
        AttributeInstance sc = ghost.getAttribute(Attribute.SCALE);
        if (sc != null) {
            sc.setBaseValue(scale);
        }
        Material harness = Material.matchMaterial("WHITE_HARNESS"); // a harness is what makes a Happy Ghast rideable
        if (harness != null && ghost.getEquipment() != null) {
            ghost.getEquipment().setItem(EquipmentSlot.BODY, new ItemStack(harness));
        }

        UUID displayId = null;
        if (useModel) {
            float ds = (float) (plugin.num("chains.air.tier2.nimbus.display-scale", 3.6) * (scale / 0.6));
            ItemDisplay d = w.spawn(at, ItemDisplay.class, e -> {
                e.setPersistent(false);
                e.setItemStack(cloudItem());
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setTeleportDuration(2);
                e.setViewRange(4.0f);
                e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(ds), new Quaternionf()));
            });
            displayId = d.getUniqueId();
        }
        ghost.addPassenger(p);
        plugin.chains().startCooldown(p, "nimbus", plugin.num("chains.air.tier2.nimbus.cooldown-seconds", 45));
        byOwner.put(id, new Nimbus(id, ghost.getUniqueId(), displayId));
        plugin.fx().sounds(at, "chains.air.tier2.nimbus.sounds");
        plugin.fx().particle(Particle.CLOUD, at, 60, 1.2, 0.6, 1.2, 0.1);
        if (task == null) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
        }
    }

    private void tick() {
        run++;
        long now = System.currentTimeMillis();
        long despawnMs = (long) (plugin.num("chains.air.tier2.nimbus.despawn-seconds", 10.0) * 1000);
        double contact = Math.max(1.0, plugin.num("chains.air.tier2.nimbus.contact-radius", 2.4));
        int effTicks = (int) Math.round(plugin.num("chains.air.tier2.nimbus.cloudy-seconds", 5.0) * 20);

        Iterator<Nimbus> it = byOwner.values().iterator();
        while (it.hasNext()) {
            Nimbus n = it.next();
            Player owner = Bukkit.getPlayer(n.owner);
            Entity ghost = Bukkit.getEntity(n.ghost);
            if (owner == null || !owner.isOnline() || owner.isDead() || ghost == null || !ghost.isValid()
                    || !plugin.chains().isTier2(owner, ChainType.AIR)) {
                it.remove();
                discard(n);
                continue;
            }
            // 10 s without a rider -> gone; a rider resets the countdown.
            if (ghost.getPassengers().isEmpty()) {
                if (n.emptySince == 0) {
                    n.emptySince = now;
                } else if (now - n.emptySince >= despawnMs) {
                    it.remove();
                    discard(n);
                    continue;
                }
            } else {
                n.emptySince = 0;
            }
            Location gl = ghost.getLocation();
            if (n.display != null) {
                Entity d = Bukkit.getEntity(n.display);
                if (d != null && d.isValid()) {
                    d.teleport(gl.clone().add(0, 0.35, 0));
                }
            }
            plugin.fx().particle(Particle.CLOUD, gl, 5, 1.2, 0.5, 1.2, 0.02);
            if (run % 3 == 0) {
                plugin.fx().particle(Particle.POOF, gl.clone().add(0, -0.4, 0), 3, 1.0, 0.2, 1.0, 0.02);
            }
            // Contact effect (once per application, never on the owner).
            for (Entity e : ghost.getNearbyEntities(contact, contact, contact)) {
                if (!(e instanceof Player target) || target.getUniqueId().equals(n.owner)
                        || !plugin.targets().isValidEnemy(owner, target)) {
                    continue;
                }
                Long until = cloudyUntil.get(target.getUniqueId());
                if (until != null && now < until) {
                    continue;
                }
                cloudyUntil.put(target.getUniqueId(), now + effTicks * 50L + 500L);
                target.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, effTicks, 0, false, true, true));
                target.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, effTicks, 0, false, true, true));
                plugin.fx().particle(Particle.CLOUD, target.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.05);
                plugin.actionBar(target, "cloudy");
            }
        }
        if (cloudyUntil.size() > 64) {
            cloudyUntil.values().removeIf(t -> t < now);
        }
        if (byOwner.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void discard(Nimbus n) {
        Entity ghost = Bukkit.getEntity(n.ghost);
        if (ghost != null) {
            for (Entity passenger : new java.util.ArrayList<>(ghost.getPassengers())) {
                ghost.removePassenger(passenger);
            }
            ghost.remove();
        }
        if (n.display != null) {
            Entity d = Bukkit.getEntity(n.display);
            if (d != null) {
                d.remove();
            }
        }
    }

    public void remove(UUID owner) {
        Nimbus n = byOwner.remove(owner);
        if (n != null) {
            discard(n);
        }
        if (byOwner.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void clearAll() {
        for (UUID id : new java.util.ArrayList<>(byOwner.keySet())) {
            remove(id);
        }
        cloudyUntil.clear();
    }
}
