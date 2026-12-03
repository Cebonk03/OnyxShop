package com.onyxshop.util.layouts;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Guards sparse explicit slots: page size must cover the highest static slot, not just item count. */
class PageLayoutTest {
   @Test
   void expandsToSparseStaticSlotInsteadOfDroppingIt() {
      PageLayout layout = new PageLayout("audit");
      layout.add("soft");
      layout.set(44, "static");

      List<String> built = layout.build(null, 54);

      assertEquals(45, built.size());
      assertEquals("soft", built.get(0));
      assertEquals("static", built.get(44));
   }

   @Test
   void keepsStaticSlotWithinTheRequestedCapacity() {
      PageLayout layout = new PageLayout("audit");
      layout.set(9, "static");

      List<String> built = layout.build(null, 18);

      assertEquals(18, built.size());
      assertEquals("static", built.get(9));
   }
}
