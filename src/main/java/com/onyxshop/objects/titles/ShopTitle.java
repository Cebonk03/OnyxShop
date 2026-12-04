package com.onyxshop.objects.titles;

import com.onyxshop.files.Translatable;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.UserManager;
import org.bukkit.entity.Player;

/**
* Shop title supporting Java and Bedrock variants plus dynamic page placeholders,
* resolved per player locale at render time.
*/
public class ShopTitle {
   private final ShopTitle.Title title;
   private final ShopTitle.Title bedrockTitle;

   public ShopTitle(Translatable javaTitle) {
      this(javaTitle, null);
   }

   public ShopTitle(Translatable javaTitle, Translatable bedrockTitle) {
      this.title = new ShopTitle.Title(javaTitle);
      this.bedrockTitle = bedrockTitle == null ? this.title : new ShopTitle.Title(bedrockTitle);
   }

   public Translatable getTitle() {
      return this.title.get();
   }

   public Translatable getBedrockTitle() {
      return this.bedrockTitle.get();
   }

   public String getRaw() {
      return this.title.getRaw();
   }

   public Translatable getTitle(Player player, int page, int totalPages) {
      return (UserManager.getUser(player).isBedrock() ? this.bedrockTitle : this.title).getTitle(player, page, totalPages);
   }

   public boolean isStatic() {
      return this.title.isStatic() && this.bedrockTitle.isStatic();
   }

   private static class Title {
      private final Translatable title;
      private final boolean dynamicPages;
      private final boolean placeholders;

      private Title(Translatable javaTitle) {
         this.title = javaTitle;
         this.dynamicPages = javaTitle.toString().contains("%page%") || javaTitle.toString().contains("%pages%");
         this.placeholders = PlaceholderAPIHook.hasPlaceholders(javaTitle.toString().replace("%page%", "").replace("%pages%", ""));
      }

      private Translatable get() {
         return this.title;
      }

      private String getRaw() {
         return this.title.toString();
      }

      private Translatable getTitle(Player player, int page, int totalPages) {
         Translatable resolvedTitle = this.title;
         if (this.dynamicPages) {
            resolvedTitle = this.title.replace("%page%", page + "").replace("%pages%", totalPages + "");
         }

         if (this.placeholders) {
            resolvedTitle = resolvedTitle.translate(player);
         }

         return resolvedTitle;
      }

      private boolean isStatic() {
         return !this.dynamicPages && !this.placeholders;
      }
   }
}
