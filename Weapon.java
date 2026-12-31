package me.legendary;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public enum Weapon {
    SOLAR_BLADE(Material.GOLDEN_SWORD, "Solar Blade", NamedTextColor.GOLD,
            "Huge blast and lightning around you", 20, 11),
    BLOOD_TRIDENT(Material.TRIDENT, "Blood Trident", NamedTextColor.DARK_RED,
            "Lightning on your target and 10 piglins for 15s", 20, 13),
    TITAN_CLUB(Material.WOODEN_SHOVEL, "Titan Club", NamedTextColor.YELLOW,
            "Slam the ground and launch enemies", 20, 15);

    public final Material material;
    public final String title, ability;
    public final NamedTextColor color;
    public final int cooldownSeconds, slot;

    Weapon(Material material, String title, NamedTextColor color, String ability, int cooldown, int slot) {
        this.material = material;
        this.title = title;
        this.color = color;
        this.ability = ability;
        this.cooldownSeconds = cooldown;
        this.slot = slot;
    }

    public ItemStack create(NamespacedKey key) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.itemName(Component.text(title, color));
        meta.lore(List.of(
                plain("Press F: " + ability, NamedTextColor.GRAY),
                plain("Cooldown: " + cooldownSeconds + "s", NamedTextColor.DARK_GRAY)));
        meta.setUnbreakable(true);
        if (this != TITAN_CLUB) meta.setItemModel(new NamespacedKey("legendary", name().toLowerCase(java.util.Locale.ROOT)));
        if (this == SOLAR_BLADE) meta.addEnchant(Enchantment.SHARPNESS, 6, true);
        if (this == BLOOD_TRIDENT) {
            meta.addEnchant(Enchantment.LOYALTY, 3, true);
            meta.addEnchant(Enchantment.IMPALING, 5, true);
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, name());
        item.setItemMeta(meta);
        return item;
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
