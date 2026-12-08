package com.onyxshop.util;

import java.util.regex.Pattern;

/** Removes the language palette's MiniMessage tags when Adventure cannot be loaded. */
public final class MiniMessageFallback {
   private static final Pattern PALETTE = Pattern.compile(
      "</?(?:dark_gray|gray|white|gold|green|red|yellow|aqua|light_purple|bold|strikethrough|reset)>"
   );

   private MiniMessageFallback() {
   }

   public static String stripPalette(String message) {
      return PALETTE.matcher(message).replaceAll("");
   }
}
