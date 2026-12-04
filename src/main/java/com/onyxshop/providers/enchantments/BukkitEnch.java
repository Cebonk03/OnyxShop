package com.onyxshop.providers.enchantments;

import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.util.XMaterial;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.jetbrains.annotations.Nullable;

/**
 * Vanilla Bukkit enchantment adapter used by {@link EnchantsProvider}.
 *
 * Applies enchantments directly to item stacks and creates enchanted books.
 * Must be invoked on the server thread because it mutates live item metadata.
 */
public class BukkitEnch {
   public BukkitEnch() {
   }

   public String getName(SimpleEnchantment simpleEnchantment) {
      return ((Enchantment)simpleEnchantment.getEnchant()).getName();
   }

   public boolean canEnchantItem(ItemStack itemStack, Enchantment enchantment) {
      if (!OnyxShop.getInstance().allowUnsafeEnchants && XMaterial.matchXMaterial(itemStack) != XMaterial.ENCHANTED_BOOK) {
         if (enchantment.canEnchantItem(itemStack)) {
            for (Enchantment otherEnchantment : itemStack.getEnchantments().keySet()) {
               if (enchantment.conflictsWith(otherEnchantment)) {
                  SendMessage.errorMessage(
                     "Could not add enchantment '"
                        + enchantment.getKey().getKey()
                        + "' to this shop item because it conflicts with enchantment '"
                        + otherEnchantment.getKey().getKey()
                        + "'"
                  );
                  return false;
               }
            }

            return true;
         } else {
            SendMessage.errorMessage("Could not apply enchantment '" + enchantment.getKey().getKey() + "' to this shop item material type");
            return false;
         }
      } else {
         return true;
      }
   }

   public ItemStack addEnchantment(ItemStack itemStack, Enchantment enchantment, int level, @Nullable DisplayItem displayItem) {
      if (itemStack.getType().equals(XMaterial.ENCHANTED_BOOK.parseMaterial())) {
         EnchantmentStorageMeta enchantmentStorageMeta = (EnchantmentStorageMeta)itemStack.getItemMeta();
         enchantmentStorageMeta.addStoredEnchant(enchantment, level, true);
         itemStack.setItemMeta(enchantmentStorageMeta);
      } else {
         itemStack.addUnsafeEnchantment(enchantment, level);
      }

      return itemStack;
   }

   public ItemStack getBook(Enchantment enchantment, int level) {
      ItemStack itemStack = new ItemStack(Material.ENCHANTED_BOOK);
      EnchantmentStorageMeta enchantmentStorageMeta = (EnchantmentStorageMeta)itemStack.getItemMeta();
      enchantmentStorageMeta.addStoredEnchant(enchantment, level, true);
      itemStack.setItemMeta(enchantmentStorageMeta);
      return itemStack;
   }
}
