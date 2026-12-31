package me.legendary;

import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public class Menu implements InventoryHolder {
    private final Inventory inventory;

    public Menu(NamespacedKey key, Predicate<Weapon> taken) {
        inventory = Bukkit.createInventory(this, 27, Component.text("LEGENDARY WEAPONS"));
        ItemStack filler = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        meta.setHideTooltip(true);
        filler.setItemMeta(meta);
        for (int i = 0; i < 27; i++) inventory.setItem(i, filler);
        for (Weapon w : Weapon.values()) inventory.setItem(w.slot, taken.test(w) ? barrier(w) : w.create(key));
    }

    public static ItemStack barrier(Weapon w) {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.itemName(Component.text(w.title + " is already taken", NamedTextColor.RED));
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
