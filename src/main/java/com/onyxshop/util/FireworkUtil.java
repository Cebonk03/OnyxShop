package com.onyxshop.util;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.FireworkEffect;
import org.bukkit.FireworkEffect.Builder;
import org.bukkit.FireworkEffect.Type;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;

/**
 * Reads firework options ({@code duration}, {@code colors}, {@code fade-colors},
 * {@code flicker}, {@code trail}, {@code shape}) from item config and applies
 * them to a firework meta, or serializes an existing firework back to a map.
 */
public class FireworkUtil {
   public FireworkUtil() {
   }

   /**
    * Applies the section's firework options to {@code itemStack} in place.
    *
    * @throws ItemLoadException when a shape/flicker/trail is requested without
    *     the colors the client needs to render it
    */
   public static ItemStack addEffect(ItemStack itemStack, ConfigurationSection section) throws ItemLoadException {
      FireworkMeta fireworkMeta = (FireworkMeta)itemStack.getItemMeta();
      if (section.getInt("duration", 3) != 0) {
         fireworkMeta.setPower(section.getInt("duration", 3));
      }

      if (section.contains("flicker") || section.contains("trail") || section.contains("shape") || section.contains("fade-colors")) {
         if (section.getStringList("colors").isEmpty()) {
            throw new ItemLoadException("To apply a flicker, trail or firework type you need to give the firework at least one color using the 'colors' option");
         }

         Builder builder = FireworkEffect.builder();
         List<FireworkUtil.FireworkColor> colors = FireworkUtil.FireworkColor.matchColorsNames(section.getStringList("colors"));
         if (!colors.isEmpty()) {
            colors.forEach(color -> builder.withColor(color.parseColor()));
         } else {
            builder.withColor(FireworkUtil.FireworkColor.WHITE.parseColor());
         }

         if (!section.getStringList("fade-colors").isEmpty()) {
            FireworkUtil.FireworkColor.matchColorsNames(section.getStringList("fade-colors")).forEach(color -> builder.withFade(color.parseColor()));
         }

         if (section.getBoolean("flicker", false)) {
            builder.withFlicker();
         }

         if (section.getBoolean("trail", false)) {
            builder.trail(true);
         }

         if (section.getString("shape") != null) {
            try {
               builder.with(Type.valueOf(section.getString("shape").toUpperCase(Locale.ENGLISH)));
            } catch (IllegalArgumentException exception) {
               SendMessage.errorMessage("Could not add the firework shape '" + section.getString("shape") + "'");
            }
         }

         fireworkMeta.addEffect(builder.build());
      }

      itemStack.setItemMeta(fireworkMeta);
      return itemStack;
   }

   /** Serializes the first firework effect into a name/count based option map. */
   public static Map<String, Object> serialize(FireworkMeta fireworkMeta) {
      HashMap serialized = new HashMap();
      serialized.put("duration", fireworkMeta.getPower());
      if (!fireworkMeta.hasEffects()) {
         return serialized;
      } else {
         FireworkEffect fireworkEffect = (FireworkEffect)fireworkMeta.getEffects().get(0);
         serialized.put("colors", fireworkEffect.getColors().stream().map(color -> FireworkUtil.FireworkColor.matchColor(color.asRGB()).name()).collect(Collectors.toList()));
         serialized.put(
            "fade-colors", fireworkEffect.getFadeColors().stream().map(color -> FireworkUtil.FireworkColor.matchColor(color.asRGB()).name()).collect(Collectors.toList())
         );
         serialized.put("shape", fireworkEffect.getType().name());
         serialized.put("trail", fireworkEffect.hasTrail());
         serialized.put("flicker", fireworkEffect.hasFlicker());
         return serialized;
      }
   }

   /** Legacy firework color ids and their RGB values. */
   public static enum FireworkColor {
      WHITE(0, 15790320),
      ORANGE(1, 15435844),
      MAGENTA(2, 12801229),
      LIGHT_BLUE(3, 6719955),
      YELLOW(4, 14602026),
      LIME(5, 4312372),
      PINK(6, 14188952),
      GRAY(7, 4408131),
      LIGHT_GRAY(8, 11250603),
      CYAN(9, 2651799),
      PURPLE(10, 8073150),
      BLUE(11, 2437522),
      BROWN(12, 5320730),
      GREEN(13, 3887386),
      RED(14, 11743532),
      BLACK(15, 1973019);

      int id;
      int rgb;

      private FireworkColor(int id, int rgb) {
         this.id = id;
         this.rgb = rgb;
      }

      /** Resolves a color by its enum-style name, or null when unknown. */
      public static FireworkUtil.FireworkColor matchColor(String name) {
         for (FireworkUtil.FireworkColor fireworkColor : values()) {
            if (fireworkColor.name().equalsIgnoreCase(name)) {
               return fireworkColor;
            }
         }

         return null;
      }

      /** Resolves the known color names, silently skipping unknown ones. */
      public static List<FireworkUtil.FireworkColor> matchColorsNames(List<String> names) {
         ArrayList matchedColors = new ArrayList();

         for (String name : names) {
            for (FireworkUtil.FireworkColor fireworkColor : values()) {
               if (fireworkColor.name().equalsIgnoreCase(name)) {
                  matchedColors.add(fireworkColor);
               }
            }
         }

         return matchedColors;
      }

      /** Resolves comma-separated legacy color ids, skipping unparsable entries. */
      public static List<FireworkUtil.FireworkColor> matchColorsIds(String ids) {
         ArrayList matchedColors = new ArrayList();

         for (String idText : ids.split(",")) {
            try {
               for (FireworkUtil.FireworkColor fireworkColor : values()) {
                  if (fireworkColor.id == Integer.parseInt(idText)) {
                     matchedColors.add(fireworkColor);
                  }
               }
            } catch (NumberFormatException exception) {
            }
         }

         return matchedColors;
      }

      public static FireworkUtil.FireworkColor getFromID(int id) {
         for (FireworkUtil.FireworkColor fireworkColor : values()) {
            if (fireworkColor.id == id) {
               return fireworkColor;
            }
         }

         return null;
      }

      public static FireworkUtil.FireworkColor matchColor(int rgb) {
         for (FireworkUtil.FireworkColor fireworkColor : values()) {
            if (fireworkColor.rgb == rgb) {
               return fireworkColor;
            }
         }

         return null;
      }

      public Color getColor() {
         return Color.decode(String.valueOf(this.rgb));
      }

      public org.bukkit.Color parseColor() {
         return org.bukkit.Color.fromRGB(this.rgb);
      }

      public int getId() {
         return this.id;
      }
   }
}
