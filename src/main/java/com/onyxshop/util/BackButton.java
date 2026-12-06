package com.onyxshop.util;

import com.onyxshop.files.ConfigManager;

/**
 * Toggles for the {@code disable-back.*} config keys, controlling whether a
 * "back" button/command is offered in the direct shop command, console and
 * search flows. Values are loaded once by {@link #init()}.
 */
public final class BackButton {
   public static boolean DIRECT_CONSOLE;
   public static boolean DIRECT;
   public static boolean SHOP_SEARCH;

   public BackButton() {
   }

   public static void init() {
      DIRECT = ConfigManager.getGui().getBoolean("disable-back.direct-shop-command");
      DIRECT_CONSOLE = ConfigManager.getGui().getBoolean("disable-back.direct-shop-command-console");
      SHOP_SEARCH = ConfigManager.getGui().getBoolean("disable-back.shop-search", true);
   }
}
