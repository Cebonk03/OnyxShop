package com.onyxshop.objects.titles;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.UserManager;
import org.bukkit.entity.Player;

/**
* Localized GUI title with a Bedrock variant, resolved per player locale at render time.
*/
public class GUITitle {
   private final Map<Locale, GUITitle.Localized> variants = new HashMap<>();

   public GUITitle(Lang lang, String title) {
      for (Locale locale : Lang.getLocales()) {
         Translatable javaTitle = lang.get(locale);
         Translatable bedrockTitle = Lang.getOrNull(title, locale);
         this.variants.put(locale, new GUITitle.Localized(javaTitle, bedrockTitle == null ? javaTitle : bedrockTitle));
      }
   }

   public Translatable getTitle(Player player) {
      GUITitle.Localized localized = this.variants.getOrDefault(UserManager.getUser(player).getLocale(), this.variants.get(Lang.getDefaultLocale()));
      if (UserManager.getUser(player).isBedrock()) {
         return localized.bedrockPlaceholders ? localized.bedrockTitle.translate(player) : localized.bedrockTitle;
      } else {
         return localized.placeholders ? localized.title.translate(player) : localized.title;
      }
   }

   private static final class Localized {
      private final Translatable title;
      private final boolean placeholders;
      private final Translatable bedrockTitle;
      private final boolean bedrockPlaceholders;

      private Localized(Translatable javaTitle, Translatable bedrockTitle) {
         this.title = javaTitle;
         this.placeholders = PlaceholderAPIHook.hasPlaceholders(javaTitle.toString());
         this.bedrockTitle = bedrockTitle;
         this.bedrockPlaceholders = PlaceholderAPIHook.hasPlaceholders(bedrockTitle.toString());
      }
   }
}
