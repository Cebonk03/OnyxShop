package com.onyxshop.util.exceptions;

import com.onyxshop.files.Translatable;
import org.bukkit.ChatColor;

/** Thrown when a shop-stand entry cannot be unloaded. */
public class StandUnloadException extends Exception {
   public StandUnloadException(String message) {
      super(message);
   }

   public StandUnloadException(Translatable text) {
      super(ChatColor.stripColor(text.getLegacy()));
   }
}
