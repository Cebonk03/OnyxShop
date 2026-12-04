package com.onyxshop.providers.enchantments;

import com.onyxshop.objects.DisplayItem;
import com.onyxshop.providers.EnchantsProvider;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable value object describing one enchantment entry in a shop item.
 *
 * <p>Bundles the backend {@link EnchantsProvider.Provider} with the backend-specific
 * enchantment handle, its key, and the configured level. Instances are read-only
 * after construction.
 */
public class SimpleEnchantment {
   private final EnchantsProvider.Provider provider;
   private final Object enchant;
   private final String key;
   private final int lvl;

   public SimpleEnchantment(EnchantsProvider.Provider provider, Object enchantHandle, String enchantKey, int level) {
      this.provider = provider;
      this.enchant = enchantHandle;
      this.key = enchantKey;
      this.lvl = level;
   }

   public EnchantsProvider.Provider getProvider() {
      return this.provider;
   }

   public Object getEnchant() {
      return this.enchant;
   }

   public String getKey() {
      return this.key;
   }

   public int getLvl() {
      return this.lvl;
   }

   public boolean canEnchant(ItemStack itemStack) {
      return EnchantsProvider.canEnchant(itemStack, this);
   }

   public ItemStack getBook() {
      return EnchantsProvider.getBook(this);
   }

   public String getName() {
      return EnchantsProvider.getName(this);
   }

   public ItemStack enchantItem(ItemStack itemStack, @Nullable DisplayItem displayItem) {
      return EnchantsProvider.enchantItem(itemStack, this, displayItem);
   }
}
