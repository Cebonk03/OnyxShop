package com.onyxshop.methodes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Guards provider-item serialization: a stack amount must be written alongside price. */
class CreateItemStackSizeTest {
   @Test
   void writesStackSizeForProviderStacks() {
      Map<String, Object> shopItem = new HashMap<>();
      CreateItem.putStackSize(shopItem, 64);
      assertEquals(64, shopItem.get("stack-size"));
   }

   @Test
   void omitsStackSizeForSingleItems() {
      Map<String, Object> shopItem = new HashMap<>();
      CreateItem.putStackSize(shopItem, 1);
      assertFalse(shopItem.containsKey("stack-size"));
   }
}
