package com.onyxshop.util;

import java.util.List;

/**
 * Slot layout contract used when splitting a purchase into pages. Implementations
 * decide which slot indexes exist and how a page is rendered.
 */
public interface ItemLayout {
   /** True when this layout defines the given slot. */
   boolean containsKey(int slotIndex);

   /** Adds a rendered line to the layout. */
   void add(String line);

   /** Sets the rendered line for a slot. */
   void set(int slotIndex, String line);

   /**
    * Renders the layout as a list of lines.
    *
    * @param requestedSize requested number of pages/items; may be null
    * @param maxStackSize maximum stack size used to split entries
    */
   List<String> build(Integer requestedSize, int maxStackSize);
}
