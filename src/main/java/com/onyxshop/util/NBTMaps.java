package com.onyxshop.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;

/**
 * Translation table between legacy item NBT keys ({@code SkullOwner::Id}) and
 * modern data-component keys ({@code profile::id}). {@link #getTag(String)} picks
 * the representation the running server understands and warns, when asked, about
 * tags that do not exist on that version.
 *
 * <p>Keys may list version-gated alternatives such as
 * {@code "1.20.5|hide_tooltip"}; the first alternative supported by
 * {@link ServerInfo#getVersion()} wins. The {@link #registered} set is filled
 * once from the active version module through reflection and is immutable
 * afterwards.</p>
 */
public enum NBTMaps {
   MAX_STACK_SIZE(null, "max_stack_size"),
   MAX_DAMAGE(null, "max_damage"),
   DAMAGE("Damage", "damage"),
   UNBREAKABLE("Unbreakable", "unbreakable"),
   NAME("display::Name", "item_name"),
   DISPLAYNAME("display::Name", "custom_name"),
   LORE("display::Lore", "lore"),
   RARITY(null, "rarity"),
   ENCHANTMENTS("Enchantments", "enchantments"),
   CAN_PLACE_ON("CanPlaceOn", "can_place_on"),
   CAN_BREAK("CanDestroy", "can_break"),
   ATTRIBUTE_MODIFIERS("AttributeModifiers", "attribute_modifiers"),
   CUSTOM_MODEL_DATA("CustomModelData", "custom_model_data"),
   ITEM_MODEL(null, "item_model"),
   HIDE_FLAGS("HideFlags", "1.20.5|hide_tooltip", "1.21.5|tooltip_display"),
   REPAIR_COST("RepairCost", "repair_cost"),
   CREATIVE_SLOT_LOCK(null, "creative_slot_lock"),
   ENCHANTMENT_GLINT(null, "enchantment_glint_override"),
   INTANGIBLE_PROJECTILE(null, "intangible_projectile"),
   FOOD(null, "food"),
   TOOL(null, "tool"),
   STORED_ENCHANTMENTS("StoredEnchantments", "stored_enchantments"),
   ARMOR_COLOR("display::color", "dyed_color"),
   MAP_COLOR("display::MapColor", "map_color"),
   MAP_ID("map", "map_id"),
   MAP_DECORATIONS("Decorations", "map_decorations"),
   MAP_POST_PROCESSING("map_scale_direction", "map_post_processing"),
   CHARGED_PROJECTILES("ChargedProjectiles", "charged_projectiles"),
   BUNDLE_CONTENTS("Items", "bundle_contents"),
   BASE_POTION("Potion", "potion_contents::potion"),
   CUSTOM_POTION_EFFECTS("custom_potion_effects", "potion_contents::custom_effects"),
   CUSTOM_POTION_COLOR("CustomPotionColor", "potion_contents::custom_color"),
   SUSPICIOUS_STEW_EFFECTS("effects", "suspicious_stew_effects"),
   WRITEABLE_BOOK_CONTENT(null, "writable_book_content"),
   WRITTEN_BOOK_CONTENT("pages", "written_book_content::pages"),
   BOOK_AUTHOR("author", "written_book_content::author"),
   BOOK_TITLE("title", "written_book_content::title"),
   TRIM_MATERIAL("Trim::material", "trim::material"),
   TRIM_PATTERN("Trim::pattern", "trim::pattern"),
   DEBUG_STICK("DebugProperty", "debug_stick_state"),
   ENTITY_DATA("EntityTag", "entity_data"),
   BUCKET_ENTITY_DATA("BucketVariantTag", "bucket_entity_data"),
   BLOCK_ENTITY_DATA("BlockEntityTag", "block_entity_data"),
   INSTRUMENT("instrument", "instrument"),
   RECIPES("Recipes", "recipes"),
   LODESTONE_TRACKER("LodestoneTracked", "lodestone_tracker"),
   FIREWORK_EXPLOSION("Explosion", "firework_explosion"),
   FIREWORK_EXPLOSIONS("Fireworks::Explosions", "fireworks::explosions"),
   FIREWORK_FLIGHT_DURATION("Fireworks::Flight", "fireworks::flight_duration"),
   SKULLOWNER_ID("SkullOwner::Id", "profile::id"),
   SKULLOWNER_NAME("SkullOwner::Name", "profile::name"),
   SKULLOWNER_PROPERTIES("SkullOwner::Properties", "profile::properties"),
   BANNER_PATTERNS("BlockEntityTag::Patterns", "banner_patterns"),
   BASE_COLOR("BlockEntityTag::Base", "base_color"),
   PUBLIC_BUKKIT_VALUES("PublicBukkitValues", "custom_data::PublicBukkitValues"),
   CUSTOM_DATA("", "custom_data::");

   final String NBT;
   final String COMPOUND;
   static final Set<String> registered = getRegistered();

   private NBTMaps(String legacyTag, String componentTag) {
      this.NBT = legacyTag;
      this.COMPOUND = componentTag;
   }

   private NBTMaps(String legacyTag, String... candidates) {
      this.NBT = legacyTag;
      String componentTag = null;

      for (String candidate : candidates) {
         if (!candidate.contains("|")) {
            componentTag = candidate;
         } else if (ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.getFromSimple(candidate.split("\\|")[0]))) {
            componentTag = candidate.split("\\|")[1];
         }
      }

      this.COMPOUND = componentTag == null ? candidates[0] : componentTag;
   }

   /** Returns the key form matching the running server's capabilities. */
   public String getTag() {
      return ServerInfo.supportsComponents() ? this.COMPOUND : this.NBT;
   }

   /** Resolves a batch of tag names with one shared warning policy. */
   public static List<String> getTags(boolean warnOnMismatch, String... tags) {
      return Arrays.stream(tags).map(element -> getTag(element, null, null, warnOnMismatch)).collect(Collectors.toList());
   }

   public static String getTag(String tagName) {
      return getTag(tagName, null, null, true);
   }

   public static String getTag(String tagName, String origin, String configPath) {
      return getTag(tagName, origin, configPath, true);
   }

   /**
    * Resolves {@code tagName} to the key for the current server version.
    *
    * @param origin caller description used in error messages
    * @param configPath config location reported alongside warnings; may be null
    * @param warnOnMismatch when true, unresolved or version-incompatible tags
    *     are reported to the console and the player-facing log
    * @return the resolved key, or the original name when it cannot be resolved
    */
   public static String getTag(String tagName, String origin, String configPath, boolean warnOnMismatch) {
      boolean supportsComponents = ServerInfo.supportsComponents();
      NBTMaps nbtMap = null;
      boolean matchedPrefix = false;
      if (tagName.contains("::")) {
         try {
            nbtMap = getFromSimple(tagName);
         } catch (IllegalArgumentException exception) {
         }
      } else {
         try {
            nbtMap = getFromSimple(tagName);
         } catch (IllegalArgumentException exception) {
            for (NBTMaps candidate : values()) {
               if (candidate.NBT != null && candidate.NBT.contains("::") && candidate.NBT.split("::")[0].equals(tagName)) {
                  nbtMap = candidate;
                  matchedPrefix = true;
                  break;
               }

               if (candidate.COMPOUND != null && candidate.COMPOUND.contains("::") && candidate.COMPOUND.split("::")[0].equals(tagName)) {
                  nbtMap = candidate;
                  matchedPrefix = true;
                  break;
               }
            }
         }
      }

      if (nbtMap != null) {
         String resolvedTag = !supportsComponents ? nbtMap.NBT : nbtMap.COMPOUND;
         if (resolvedTag == null) {
            if (warnOnMismatch) {
               SendMessage.warnMessage("Found incompatible NBT tag: NBT tag for given component tag '" + tagName + "' doesn't exist for current MC version");
               if (configPath != null) {
                  logPath(configPath, origin);
               }
            }

            return tagName;
         } else {
            resolvedTag = matchedPrefix ? resolvedTag.split("::")[0] : resolvedTag;
            if (!tagName.equals(resolvedTag) && warnOnMismatch) {
               SendMessage.warnMessage(
                  "Found incompatible NBT/component tag for current minecraft version: Did you mean '"
                     + resolvedTag
                     + "' instead of '"
                     + tagName
                     + "'?\nPlease correct the value manually in config to get rid of this message"
               );
               if (configPath != null) {
                  logPath(configPath, origin);
               }
            }

            return resolvedTag;
         }
      } else if (!supportsComponents || !tagName.startsWith(CUSTOM_DATA.COMPOUND) && !registered.contains(tagName.split("::")[0])) {
         if (supportsComponents && !tagName.startsWith(CUSTOM_DATA.COMPOUND)) {
            if (warnOnMismatch) {
               SendMessage.warnMessage("Found unknown component tag '" + tagName + "' for current minecraft version, check spelling or make sure it exists");
               if (configPath != null) {
                  logPath(configPath, origin);
               }
            }

            return CUSTOM_DATA.COMPOUND + tagName;
         } else {
            return tagName;
         }
      } else {
         return tagName;
      }
   }

   private static NBTMaps getFromSimple(String tagName) {
      for (NBTMaps nbtMap : values()) {
         if (nbtMap.NBT != null && nbtMap.NBT.equals(tagName) || nbtMap.COMPOUND != null && nbtMap.COMPOUND.equals(tagName)) {
            return nbtMap;
         }
      }

      throw new IllegalArgumentException();
   }

   /** Reports a problem against either a config file path or the shops file. */
   private static void logPath(String path, String origin) {
      if (origin == null) {
         SendMessage.errorItemConfig(Lang.ITEMS_PATH_IN_CONFIG.get().toString().replace("%location%", path));
      } else {
         SendMessage.errorItemShops(Lang.ITEMS_LOCATION_IN_SHOPS.get().toString().replace("%section%", origin).replace("%location%", path));
      }
   }

   /**
    * Asks the active version module for its set of supported component keys via
    * reflection. Returns an empty set when components are unsupported, so tag
    * validation degrades to a no-op on legacy servers.
    */
   private static Set<String> getRegistered() {
      if (!ServerInfo.supportsComponents()) {
         return new HashSet<>();
      } else {
         try {
            String versionHandlerClass = OnyxShop.getInstance().versionHandler.getClass().getName();
            return (Set<String>)ReflectUtil.invokeLegacyVersionMethod("getRegistered", versionHandlerClass + "$Components");
         } catch (Exception exception) {
            return new HashSet<>();
         }
      }
   }

   private static void doExistCheck() {
      for (NBTMaps nbtMap : values()) {
         if (!registered.contains(nbtMap.COMPOUND.split("::")[0])) {
            SendMessage.errorMessage("!! Mapping for '" + nbtMap.COMPOUND + "' doesn't exist anymore or got renamed in current minecraft version!");
         }
      }
   }
}
