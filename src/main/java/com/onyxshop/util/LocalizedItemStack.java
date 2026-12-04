package com.onyxshop.util;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import com.onyxshop.files.Lang;
import com.onyxshop.providers.UserManager;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * An item stack that may have per-locale variants. Reads fall back to the
 * configured default locale when the player's locale has no variant.
 *
 * <p>{@link #getItem(Player)} returns the stored instance without cloning;
 * {@link #getItem()} clones before returning. Treat the lookup maps as immutable
 * after construction.</p>
 */
public class LocalizedItemStack {
   private final ItemStack single;
   private final Map<Locale, ItemStack> variants;

   public LocalizedItemStack(ItemStack itemStack) {
      this.single = itemStack;
      this.variants = null;
   }

   public LocalizedItemStack(Map<Locale, ItemStack> variants) {
      this.single = null;
      this.variants = variants;
   }

   public ItemStack getItem(Player player) {
      if (this.single != null) {
         return this.single;
      } else {
         ItemStack localized = this.variants.get(UserManager.getUser(player).getLocale());
         return localized != null ? localized : this.variants.get(Lang.getDefaultLocale());
      }
   }

   public ItemStack getItem() {
      return this.single != null ? this.single.clone() : this.variants.get(Lang.getDefaultLocale()).clone();
   }

   public Map<Locale, ItemStack> getVariants() {
      return this.single != null ? Collections.singletonMap(Lang.getDefaultLocale(), this.single) : this.variants;
   }
}
