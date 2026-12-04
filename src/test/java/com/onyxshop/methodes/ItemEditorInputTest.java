package com.onyxshop.methodes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class ItemEditorInputTest {
   @Test
   void acceptsSentinelAndNonNegativePrices() {
      assertEquals(-1.0, ItemEditorInput.parsePrice("-1"));
      assertEquals(0.0, ItemEditorInput.parsePrice("0"));
      assertEquals(1.5, ItemEditorInput.parsePrice(" 1.5 "));
   }

   @Test
   void rejectsNonFiniteAndFractionalNegatives() {
      assertNull(ItemEditorInput.parsePrice("-0.5"));
      assertNull(ItemEditorInput.parsePrice("NaN"));
      assertNull(ItemEditorInput.parsePrice("Infinity"));
      assertNull(ItemEditorInput.parsePrice("abc"));
      assertNull(ItemEditorInput.parsePrice(null));
   }

   @Test
   void parsesIntegersWithinInclusiveBounds() {
      assertEquals(-1, ItemEditorInput.parseInt("-1", -1, 10));
      assertEquals(10, ItemEditorInput.parseInt("10", 1, 10));
      assertNull(ItemEditorInput.parseInt("0", 1, 10));
      assertNull(ItemEditorInput.parseInt("11", 1, 10));
      assertNull(ItemEditorInput.parseInt("abc", 1, 10));
      assertNull(ItemEditorInput.parseInt(null, 1, 10));
   }
}
