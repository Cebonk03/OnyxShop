package com.onyxshop.objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * Regression: sell-command items without an item requirement were paid the flat stack price
 * ({@code sellPrice * stackSize}) while the GUI displayed the per-unit, modifier-aware price
 * multiplied by the selected amount. The payout helper must delegate to the player-aware overload
 * and price per unit, matching the confirmation display.
 */
class SellCommandPricingTest {
   @Test
   void sellCommandPaysPerUnitTimesAmount() throws Exception {
      ShopItemStub item = allocate(ShopItemStub.class);

      assertEquals(6.0, SellCommandPayout.get(null, item, 3), "sell-command payout must be per unit and player-aware");
   }

   /** Prices the raw overload and the player-aware overload differently to expose the call path. */
   private static class ShopItemStub extends ShopItem {
      private ShopItemStub() {
         super(null, null, "audit.item");
      }

      @Override
      public double getSellPrice(int price) {
         return -1.0;
      }

      @Override
      public double getSellPrice(Player player, int price) {
         return 2.0 * price;
      }
   }

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
   }
}
