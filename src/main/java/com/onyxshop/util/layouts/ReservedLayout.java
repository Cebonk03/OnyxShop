package com.onyxshop.util.layouts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ItemLayout;

/**
 * Layout where slots are claimed explicitly with {@link #reserve(int)} and then
 * filled in reservation order. Filling a slot that is already occupied shifts
 * later reservations forward; items that no longer fit are reported as out of
 * range.
 */
public class ReservedLayout implements ItemLayout {
   private final String section;
   private final Map<Integer, ReservedLayout.Reserved> reserved = new HashMap<>();
   private final ArrayList<ReservedLayout.Reserved> outOfBounds = new ArrayList<>();

   public ReservedLayout(String section) {
      this.section = section;
   }

   public void reserve(int slot) {
      this.reserved.put(slot, new ReservedLayout.Reserved());
   }

   @Override
   public boolean containsKey(int slot) {
      ReservedLayout.Reserved reserved = this.reserved.get(slot);
      return reserved != null && reserved.index != null;
   }

   @Override
   public void add(String item) {
      for (ReservedLayout.Reserved reserved : this.reserved.values()) {
         if (reserved.getIndex() == null) {
            reserved.setIndex(item);
            return;
         }
      }

      this.outOfBounds.add(new ReservedLayout.Reserved(item));
   }

   @Override
   public void set(int slot, String item) {
      ReservedLayout.Reserved reserved = this.reserved.get(slot);
      if (reserved != null && reserved.index != null) {
         this.shift(slot, item);
      } else {
         this.reserved.put(slot, new ReservedLayout.Reserved(item));
      }
   }

   /** Moves the entries from {@code startSlot} forward by one slot. */
   private void shift(int startSlot, String item) {
      LinkedList<String> shiftedItems = new LinkedList<>();
      ArrayList<Integer> dirtySlots = new ArrayList<>(this.reserved.keySet());
      Collections.sort(dirtySlots);
      int lastSlot = (Integer)dirtySlots.get(dirtySlots.size() - 1);

      for (int slot = startSlot; slot < lastSlot; slot++) {
         ReservedLayout.Reserved reserved = this.reserved.get(slot);
         if (reserved != null) {
            if (shiftedItems.isEmpty() && reserved.index == null) {
               reserved.setIndex(item);
               return;
            }

            shiftedItems.add(reserved.index);
            reserved.setIndex(null);
         }
      }

      for (String shiftedItem : shiftedItems) {
         this.add(shiftedItem);
      }
   }

   @Override
   public List<String> build(Integer requestedSize, int maxSize) {
      int highestSlot = this.reserved
         .entrySet()
         .stream()
         .filter(entry -> entry.getValue().index != null)
         .map(Entry::getKey)
         .collect(Collectors.toList())
         .stream()
         .max(Integer::compareTo)
         .orElse(maxSize);
      int computedSize = Math.max(9, Math.min((int)Math.ceil(highestSlot / 9.0) * 9, maxSize));
      int slots = requestedSize == null ? computedSize : requestedSize - (OnyxShop.getInstance().navBar.isEnabled(this.section) ? 9 : 0);
      ArrayList items = new ArrayList();

      for (int slot = 0; slot < slots; slot++) {
         ReservedLayout.Reserved reserved = this.reserved.remove(slot);
         if (reserved != null && reserved.index != null) {
            items.add(reserved.getIndex());
         } else {
            items.add(null);
         }
      }

      while (items.size() < slots) {
         items.add(null);
      }

      this.outOfBounds.addAll(this.reserved.values());
      if (!this.outOfBounds.isEmpty()) {
         for (ReservedLayout.Reserved reserved : this.outOfBounds) {
            if (reserved.index != null) {
               SendMessage.warnMessage(
                  "Cannot load item '%itemPath%' because it is out of range for page size %size%"
                     .replace("%itemPath%", this.section + "." + reserved.index)
                     .replace("%size%", String.valueOf(slots))
               );
            }
         }
      }

      return items;
   }

   /** A single reserved slot and the item assigned to it, if any. */
   public static final class Reserved {
      private String index;

      public Reserved() {
      }

      public Reserved(String item) {
         this.index = item;
      }

      public void setIndex(String item) {
         this.index = item;
      }

      public String getIndex() {
         return this.index;
      }
   }
}
