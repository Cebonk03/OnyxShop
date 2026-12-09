package com.onyxshop.util.layouts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ItemLayout;

/**
 * Paged layout: soft entries fill the free slots in insertion order and static
 * entries are pinned to explicit slots. The page is sized to the highest used
 * slot, capped by the configured max size.
 */
public class PageLayout implements ItemLayout {
   private final String section;
   private final HashMap<Integer, String> staticItems = new HashMap<>();
   private final List<String> softItems = new LinkedList<>();

   public PageLayout(String section) {
      this.section = section;
   }

   @Override
   public boolean containsKey(int slot) {
      return this.staticItems.containsKey(slot);
   }

   @Override
   public void add(String item) {
      this.softItems.add(item);
   }

   @Override
   public void set(int slot, String item) {
      this.staticItems.put(slot, item);
   }

   @Override
   public List<String> build(Integer requestedSize, int maxSize) {
      // Count alone is not enough: a sparse explicit slot (for example slot 44 on a
      // six-row page) needs a page large enough to contain it, or the static item is
      // reported as out of range and disappears.
      int highestSlot = this.softItems.size() + this.staticItems.size();
      for (Integer slot : this.staticItems.keySet()) {
         highestSlot = Math.max(highestSlot, slot + 1);
      }

      int size = Math.max(9, Math.min((int)Math.ceil(highestSlot / 9.0) * 9, maxSize));
      int slots = requestedSize == null ? size : requestedSize - (OnyxShop.getInstance().navBar.isEnabled(this.section) ? 9 : 0);
      ArrayList items = new ArrayList();

      for (int slot = 0; slot < Math.min(this.softItems.size(), slots); slot++) {
         items.add(this.softItems.get(slot));
      }

      this.softItems.removeAll(items);
      ArrayList<Integer> staticSlots = new ArrayList<>(this.staticItems.keySet());
      Collections.sort(staticSlots);

      for (Integer slot : staticSlots) {
         if (slot < slots) {
            while (items.size() < slot) {
               items.add(null);
            }

            items.add(slot, this.staticItems.remove(slot));
         }
      }

      // A static slot inside the page can push soft entries past the page boundary. Keep the page
      // exactly `slots` long; displaced entries are dropped and reported as out of range below
      // instead of being rendered into the navbar row.
      while (items.size() > slots) {
         String displaced = (String)items.remove(items.size() - 1);
         if (displaced != null) {
            this.softItems.add(displaced);
         }
      }

      this.softItems.addAll(this.staticItems.values());

      while (items.size() < slots) {
         items.add(null);
      }

      if (!this.softItems.isEmpty()) {
         for (String item : this.softItems) {
            if (item != null) {
               SendMessage.warnMessage(
                  "Cannot load item '%itemPath%' because it is out of range for page size %size%"
                     .replace("%itemPath%", this.section + "." + item)
                     .replace("%size%", String.valueOf(slots))
               );
            }
         }
      }

      return items;
   }
}
