package com.onyxshop.util;

import java.util.Locale;
import com.onyxshop.files.ConfigManager;

/**
 * Item sort modes read from {@code sort-items-by}. Unknown or missing values
 * fall back to {@link #SHOP_LOAD_ORDER}.
 */
public enum SortOrder {
   SHOP_LOAD_ORDER,
   ASCENDING_SELL_PRICE,
   DESCENDING_SELL_PRICE;

   private SortOrder() {
   }

   /** Resolves the configured sort order, defaulting to shop load order. */
   public static SortOrder fromConfig() {
      String configuredName = ConfigManager.getConfig().getString("selling.sort-by", "DESCENDING_PRICE");

      try {
         return valueOf(configuredName.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException exception) {
         return SHOP_LOAD_ORDER;
      }
   }
}
