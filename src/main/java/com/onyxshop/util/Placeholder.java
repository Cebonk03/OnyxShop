package com.onyxshop.util;

import com.onyxshop.providers.PlaceholderAPIHook;
import org.bukkit.entity.Player;

/**
 * A configurable message template that mixes plugin-local keys and
 * PlaceholderAPI placeholders. The placeholder kind is detected once at
 * construction ({@link Type}); {@link #translate} applies local replacements
 * first and then hands the result to PlaceholderAPI when appropriate.
 */
public class Placeholder {
   String original;
   Placeholder.Type type;

   public Placeholder(String rawText, String... keys) {
      this.original = rawText;
      this.type = getPlaceholderType(rawText, keys);
   }

   /** True when the template contains at least one local or PAPI placeholder. */
   public static boolean isPlaceholder(String template, String... keys) {
      return getPlaceholderType(template, keys) != Placeholder.Type.NONE;
   }

   public String getRaw() {
      return this.original;
   }

   public String translate(Player player, Replacement... replacements) {
      return this.translate(this.original, player, replacements);
   }

   public String translate(Player player, String... keys) {
      return this.translate(this.original, player, keys);
   }

   public String translate(String template, Player player, Replacement... replacements) {
      if (this.type != Placeholder.Type.PAPI) {
         template = this.replace(template, replacements);
      }

      return this.type != Placeholder.Type.LOCAL ? PlaceholderAPIHook.translate(player, template) : template;
   }

   public String translate(String template, Player player, String... keys) {
      if (this.type != Placeholder.Type.PAPI) {
         template = this.replace(template, keys);
      }

      return this.type != Placeholder.Type.LOCAL ? PlaceholderAPIHook.translate(player, template) : template;
   }

   private String replace(String template, Replacement... replacements) {
      for (Replacement replacement : replacements) {
         if (template.contains(replacement.key)) {
            template = template.replace(replacement.key, replacement.value.get());
         }
      }

      return template;
   }

   private String replace(String template, String... pairs) {
      for (byte index = 0; index < pairs.length; index += 2) {
         if (template.contains(pairs[index])) {
            template = template.replace(pairs[index], pairs[index + 1]);
         }
      }

      return template;
   }

   private static Placeholder.Type getPlaceholderType(String template, String... keys) {
      String remaining = template;
      Placeholder.Type matchedType = Placeholder.Type.NONE;

      for (String key : keys) {
         if (remaining.contains(key)) {
            remaining = remaining.replaceAll(key, "");
            matchedType = Placeholder.Type.LOCAL;
         }
      }

      return PlaceholderAPIHook.hasPlaceholders(remaining)
         ? (matchedType == Placeholder.Type.LOCAL ? Placeholder.Type.BOTH : Placeholder.Type.PAPI)
         : (matchedType == Placeholder.Type.LOCAL ? Placeholder.Type.LOCAL : Placeholder.Type.NONE);
   }

   /** Which placeholder systems the template uses. */
   private static enum Type {
      LOCAL,
      PAPI,
      BOTH,
      NONE;

      private Type() {
      }
   }
}
