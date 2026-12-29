package me.legendary;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public class LegendaryWeapons extends JavaPlugin implements Listener {
    private NamespacedKey key;
    private boolean slamming;
    private final Map<String, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "weapon");
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) p.openInventory(new Menu(key).getInventory());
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
            if (p.getInventory().firstEmpty() == -1) {
                p.sendMessage(Component.text("Your inventory is full.", NamedTextColor.RED));
            } else {
                p.getInventory().addItem(w.create(key));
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

        // Raise the shovel's 2.5 base damage to the mace's 6, scaled by swing charge
        double damage = e.getDamage() + 3.5 * p.getAttackCooldown();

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

    private Weapon weaponOf(ItemStack item) {
        if (!item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (id == null) return null;
        for (Weapon w : Weapon.values()) if (w.name().equals(id)) return w;
        return null;
    }

    private boolean solar(Player p) {
        p.setVelocity(p.getLocation().getDirection().multiply(1.6).setY(0.3));
        p.getWorld().spawnParticle(Particle.FLAME, p.getLocation(), 80, 2, 0.5, 2, 0.05);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 1f);
        for (Entity en : p.getNearbyEntities(4, 2, 4)) {
            if (en instanceof LivingEntity t) {
                t.damage(6, p);
                t.setFireTicks(80);
            }
        }
        return true;
    }

    private boolean blood(Player p) {
        if (!(p.getTargetEntity(30) instanceof LivingEntity t)) {
            p.sendActionBar(Component.text("No target in sight", NamedTextColor.GRAY));
            return false;
        }
        t.getWorld().strikeLightningEffect(t.getLocation());
        t.damage(10, p);
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        p.setHealth(Math.min(max, p.getHealth() + 6));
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
