package me.legendary;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.entity.PigZombie;
import org.bukkit.Location;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public class LegendaryWeapons extends JavaPlugin implements Listener {
    private NamespacedKey key;
    private boolean slamming;
    private static final long ACTIVATION_MILLIS = 15 * 60 * 1000L;
    private NamespacedKey pickedKey, activeAtKey, activeKey, minionKey;
    private final Map<UUID, Integer> charging = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "weapon");
        pickedKey = new NamespacedKey(this, "picked");
        activeAtKey = new NamespacedKey(this, "active_at");
        activeKey = new NamespacedKey(this, "active");
        minionKey = new NamespacedKey(this, "minion_owner");
        Bukkit.getScheduler().runTaskTimer(this, this::tickActivation, 5L, 5L);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.isOp()) return true;
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) sender.sendMessage("Player is not online.");
            else {
                String picked = target.getPersistentDataContainer().get(pickedKey, PersistentDataType.STRING);
                if (picked != null) {
                    getConfig().set("taken." + picked, null);
                    saveConfig();
                }
                target.getPersistentDataContainer().remove(pickedKey);
                sender.sendMessage(target.getName() + " can pick again.");
            }
            return true;
        }
        if (sender instanceof Player p) p.openInventory(new Menu(key, this::isTaken).getInventory());
        else sender.sendMessage("Players only.");
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        for (Weapon w : Weapon.values()) {
            if (w.slot != e.getSlot()) continue;
            if (isTaken(w)) {
                p.sendMessage(Component.text("Someone already took that weapon.", NamedTextColor.RED));
            } else if (p.getPersistentDataContainer().has(pickedKey)) {
                p.sendMessage(Component.text("You already picked your legendary weapon.", NamedTextColor.RED));
            } else if (p.getInventory().firstEmpty() == -1) {
                p.sendMessage(Component.text("Your inventory is full.", NamedTextColor.RED));
            } else {
                ItemStack item = w.create(key);
                ItemMeta meta = item.getItemMeta();
                meta.getPersistentDataContainer().set(activeAtKey, PersistentDataType.LONG,
                        System.currentTimeMillis() + ACTIVATION_MILLIS);
                item.setItemMeta(meta);
                p.getInventory().addItem(item);
                p.getPersistentDataContainer().set(pickedKey, PersistentDataType.STRING, w.name());
                getConfig().set("taken." + w.name(), p.getName());
                saveConfig();
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                    if (viewer.getOpenInventory().getTopInventory().getHolder() instanceof Menu menu) {
                        menu.getInventory().setItem(w.slot, Menu.barrier(w));
                    }
                }
                p.sendMessage(Component.text("It will activate in 15 minutes.", NamedTextColor.GOLD));
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onAbility(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Weapon w = weaponOf(p.getInventory().getItemInMainHand());
        if (w == null) return;
        e.setCancelled(true);
        if (!isActive(p.getInventory().getItemInMainHand())) {
            p.sendActionBar(Component.text(w.title + " is not activated yet", NamedTextColor.RED));
            return;
        }

        String id = p.getUniqueId() + ":" + w.name();
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(id, 0L) - now;
        if (left > 0) {
            p.sendActionBar(Component.text(w.title + " ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED));
            return;
        }
        boolean used = switch (w) {
            case SOLAR_BLADE -> solar(p);
            case BLOOD_TRIDENT -> blood(p);
            case TITAN_CLUB -> titan(p);
        };
        if (used) cooldowns.put(id, now + w.cooldownSeconds * 1000L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSmash(EntityDamageByEntityEvent e) {
        if (slamming || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getDamager() instanceof Player p)) return;
        if (weaponOf(p.getInventory().getItemInMainHand()) != Weapon.TITAN_CLUB) return;

        if (!isActive(p.getInventory().getItemInMainHand())) return;

        // Twice the mace's 6 damage on a fully charged swing
        double damage = e.getDamage() + 9.5 * p.getAttackCooldown();

        double fall = p.getFallDistance();
        if (fall > 1.5 && !p.isGliding()) {
            // Mace smash curve: 4 per block for 3, then 2 for 5, then 1
            damage += 4 * Math.min(fall, 3)
                    + 2 * Math.max(0, Math.min(fall - 3, 5))
                    + Math.max(0, fall - 8);
            p.setFallDistance(0);
            p.setVelocity(p.getVelocity().setY(0.1));
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 1f, 1f);
        }
        e.setDamage(damage);
    }

    private boolean isTaken(Weapon w) {
        return getConfig().contains("taken." + w.name());
    }

    private boolean isActive(ItemStack item) {
        return item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(activeKey);
    }

    // Runs 4 times a second: counts down, shows particles for 5s, then activates
    private void tickActivation() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack item = p.getInventory().getItemInMainHand();
            Weapon w = weaponOf(item);
            if (w == null || isActive(item)) {
                charging.remove(p.getUniqueId());
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            long now = System.currentTimeMillis();
            Long at = meta.getPersistentDataContainer().get(activeAtKey, PersistentDataType.LONG);
            if (at == null) {
                at = now + ACTIVATION_MILLIS;
                meta.getPersistentDataContainer().set(activeAtKey, PersistentDataType.LONG, at);
                item.setItemMeta(meta);
                p.getInventory().setItemInMainHand(item);
            }
            if (now < at) {
                long left = (at - now) / 1000;
                p.sendActionBar(Component.text(
                        String.format("Activates in %d:%02d", left / 60, left % 60), NamedTextColor.GRAY));
                continue;
            }
            int step = charging.merge(p.getUniqueId(), 1, Integer::sum);
            Location loc = p.getLocation();
            for (int i = 0; i < 16; i++) {
                double angle = Math.PI * 2 * i / 16 + step * 0.3;
                p.getWorld().spawnParticle(Particle.END_ROD,
                        loc.clone().add(Math.cos(angle) * 1.5, (step % 10) * 0.22, Math.sin(angle) * 1.5),
                        1, 0, 0, 0, 0);
            }
            if (step >= 20) {
                meta.getPersistentDataContainer().set(activeKey, PersistentDataType.BYTE, (byte) 1);
                item.setItemMeta(meta);
                p.getInventory().setItemInMainHand(item);
                charging.remove(p.getUniqueId());
                p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.add(0, 1, 0), 150, 0.5, 1, 0.5, 0.4);
                p.getWorld().playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 2f, 1f);
                p.sendMessage(Component.text(w.title + " is now ACTIVE!", NamedTextColor.GOLD));
            }
        }
    }

    // Summoned piglins never attack their owner and drop nothing
    @EventHandler
    public void onMinionTarget(EntityTargetLivingEntityEvent e) {
        String owner = e.getEntity().getPersistentDataContainer().get(minionKey, PersistentDataType.STRING);
        if (owner != null && e.getTarget() != null && e.getTarget().getUniqueId().toString().equals(owner)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onMinionDeath(EntityDeathEvent e) {
        if (!e.getEntity().getPersistentDataContainer().has(minionKey)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    private Weapon weaponOf(ItemStack item) {
        if (!item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (id == null) return null;
        for (Weapon w : Weapon.values()) if (w.name().equals(id)) return w;
        return null;
    }

    private boolean solar(Player p) {
        // Power 6 breaks blocks (TNT is 4); passing p as the source keeps the holder unhurt
        p.getWorld().createExplosion(p.getLocation(), 6f, false, true, p);
        p.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, p.getLocation(), 8, 4, 0.5, 4);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.8f);
        for (Entity en : p.getNearbyEntities(8, 4, 8)) {
            if (en instanceof LivingEntity t) {
                t.getWorld().strikeLightningEffect(t.getLocation());
                t.damage(12, p);
                Vector away = t.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (away.lengthSquared() > 0) t.setVelocity(away.normalize().multiply(1.2).setY(0.6));
            }
        }
        return true;
    }

    private boolean blood(Player p) {
        if (!(p.getTargetEntity(30) instanceof LivingEntity t)) {
            p.sendActionBar(Component.text("Look at a player or mob", NamedTextColor.GRAY));
            return false;
        }
        t.getWorld().strikeLightningEffect(t.getLocation());
        t.damage(10, p);
        for (int i = 0; i < 10; i++) {
            double angle = Math.PI * 2 * i / 10;
            Location spot = t.getLocation().add(Math.cos(angle) * 3, 0.5, Math.sin(angle) * 3);
            PigZombie pig = t.getWorld().spawn(spot, PigZombie.class, z -> {
                z.getPersistentDataContainer().set(minionKey, PersistentDataType.STRING, p.getUniqueId().toString());
                z.setPersistent(false);
            });
            pig.setAngry(true);
            pig.setTarget(t);
            Bukkit.getScheduler().runTaskLater(this, pig::remove, 15 * 20L);
        }
        return true;
    }

    private boolean titan(Player p) {
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation(), 12, 3, 0.2, 3);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
        for (Entity en : p.getNearbyEntities(6, 3, 6)) {
            if (en instanceof LivingEntity t) {
                slamming = true;
                t.damage(8, p);
                slamming = false;
                t.setVelocity(new Vector(0, 1.1, 0));
            }
        }
        return true;
    }
}
