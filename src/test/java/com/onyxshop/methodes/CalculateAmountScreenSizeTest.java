package com.onyxshop.methodes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Guards nav-aware screen sizing: a one-row GUI must become two rows when its navbar is enabled. */
class CalculateAmountScreenSizeTest {
   @Test
   void oneRowBecomesTwoRowsWhenNavbarIsEnabled() {
      assertEquals(18, CalculateAmount.getScreenSlots(1, true));
      assertEquals(9, CalculateAmount.getScreenSlots(1, false));
   }

   @Test
   void clampsRowsAndCapacities() {
      assertEquals(54, CalculateAmount.getScreenSlots(99, true));
      assertEquals(27, CalculateAmount.getScreenSlots(3, true));
      assertEquals(9, CalculateAmount.getScreenSlots(-5, false));
   }

   @Test
   void autoSizedSingleResultKeepsAContentRowWhenNavbarIsEnabled() {
      assertEquals(18, CalculateAmount.ensureNavbarContent(9, true));
      assertEquals(9, CalculateAmount.ensureNavbarContent(9, false));
      assertEquals(54, CalculateAmount.ensureNavbarContent(54, true));
      assertEquals(9, CalculateAmount.getPageContentSlots(1, true));
      assertEquals(9, CalculateAmount.getPageContentSlots(1, false));
   }
}
