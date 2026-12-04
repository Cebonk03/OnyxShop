package com.onyxshop.objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

/**
 * Regression: sell-command items without an item requirement were paid the flat stack price
 * ({@code sellPrice * stackSize}) while the GUI displayed the per-unit price multiplied by the
 * selected amount. The payout must match the displayed amount.
 */
class SellCommandPricingTest {
   @Test
   void sellCommandPaysPerUnitTimesAmount() throws Exception {
      ShopItemStub item = allocate(ShopItemStub.class);
      setField(item, "sellPrice", 2.0);
      setField(item, "stackSize", 64);

      assertEquals(6.0, SellCommandPayout.get(item, 3), "sell-command payout must be per unit, not a flat stack price");
   }

   private static class ShopItemStub extends ShopItem {
      private ShopItemStub() {
         super(null, null, "audit.item");
      }

      @Override
      public boolean isSellCommand() {
         return true;
      }

      @Override
      public boolean isRequireItem() {
         return false;
      }

      @Override
      public int getLimitedSellMode() {
         return 0;
      }
   }

   private static <T> T allocate(Class<T> target) throws Exception {
      Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      return target.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, target));
   }

   private static void setField(Object target, String name, Object value) throws Exception {
      Class<?> type = target.getClass();
      while (type != null) {
         try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
            return;
         } catch (NoSuchFieldException exception) {
            type = type.getSuperclass();
         }
      }

      throw new NoSuchFieldException(name);
   }
}
