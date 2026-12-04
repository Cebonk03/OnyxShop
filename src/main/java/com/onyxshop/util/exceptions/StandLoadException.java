package com.onyxshop.util.exceptions;

import com.onyxshop.files.Translatable;
import org.bukkit.ChatColor;

/** Thrown when a shop-stand entry cannot be loaded. */
public class StandLoadException extends Exception {
   public StandLoadException(String message) {
      super(message);
   }

   public StandLoadException(Translatable text) {
      super(ChatColor.stripColor(text.getLegacy()));
   }
}
