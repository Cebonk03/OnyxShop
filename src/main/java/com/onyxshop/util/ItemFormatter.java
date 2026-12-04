package com.onyxshop.util;

import com.google.gson.JsonParseException;
import java.lang.reflect.InvocationTargetException;
import org.json.simple.parser.ParseException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.CreateItemMethodes;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.MusicInstrumentMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.SuspiciousStewMeta;
import org.json.simple.JSONObject;

/**
 * Parses shop item definition strings into a key/value map, builds the matching
 * {@link ItemStack}, and serializes an existing stack back into such a map. The
 * data portion is delegated to the active version module through
 * {@link VersionHandler}, so legacy NBT and modern components both survive a
 * config round trip.
 *
 * <p>All state lives in the arguments; the class is stateless and its methods
 * must run on the server thread because they touch item stacks.</p>
 */
public class ItemFormatter {
   private static final List<String> allKeys = Arrays.asList(
      "material",
      "name",
      "lore",
      "skullowner",
      "skull-texture",
      "instrument",
      "stew-effect",
      "enchantments",
      "NBTData",
      "components",
      "potiontypes",
      "CustomModelData",
      "ignored-tags",
      "id",
      "item-flags",
      "amount"
   );
   private static final OnyxShop plugin = OnyxShop.getInstance();

   public ItemFormatter() {
   }

   public static Map<String, String> serialize(String itemDefinition) {
      return getData(itemDefinition);
   }

   private static Map<String, String> getData(String itemDefinition) {
      HashMap map = new HashMap();

      for (String key : allKeys) {
         int keyIndex = itemDefinition.indexOf(key + ":");
         if (keyIndex != -1 && (keyIndex == 0 || itemDefinition.charAt(keyIndex - 1) == ' ')) {
            map.put(key, getValue(itemDefinition, key));
         }
      }

      return map;
   }

   /**
    * Reads the value of {@code key} from a definition string. Because values may
    * themselves contain colons, the scan only stops at a space that is followed
    * by another known key.
    */
   private static String getValue(String itemDefinition, String key) {
      String valueText = itemDefinition.split(key + ":", 2)[1];
      char[] chars = valueText.toCharArray();

      for (int charIndex = 0; charIndex < chars.length; charIndex++) {
         if (chars[charIndex] == ':') {
            String prefix = valueText.substring(0, charIndex);
            if (!allKeys.stream().noneMatch(keyName -> prefix.endsWith(' ' + keyName))) {
               char[] prefixChars = prefix.toCharArray();

               for (int prefixIndex = prefixChars.length; prefixIndex > 0; prefixIndex--) {
                  if (prefixChars[prefixIndex - 1] == ' ') {
                     return prefix.substring(0, prefixIndex - 1);
                  }
               }
            }
         }
      }

      return valueText;
   }

   /**
    * Builds an item stack from a parsed definition map.
    *
    * @param itemDefinition original definition string, used in error messages
    * @param index position used by {@link NBTUtils} when persisting converted data
    */
   public static ItemStack build(Map<String, String> itemIds, String itemDefinition, int index) throws ItemLoadException {
      ItemStack itemStack = CreateItemMethodes.createItemMaterialFromString(null, (String)itemIds.get("material"));
      boolean modified = false;
      ItemBuilder itemBuilder = new ItemBuilder(itemStack);
      if (itemIds.containsKey("amount")) {
         modified = true;
         if (true) {
            itemBuilder.setAmount(Integer.parseInt((String)itemIds.get("amount")));
         }
      }

      if (itemIds.containsKey("name")) {
         modified = true;
         if (true) {
            itemBuilder.setDisplayName(SendMessage.fromConfig((String)itemIds.get("name")));
         }
      }

      if (itemIds.containsKey("lore")) {
         modified = true;
         if (true) {
            itemBuilder.setCLore(Arrays.stream(((String)itemIds.get("lore")).split("\\\\n")).map(SendMessage::fromConfig).collect(Collectors.toList()));
         }
      }

      if (itemIds.containsKey("skullowner")) {
         modified = true;
         if (true) {
            itemBuilder.setOwner((String)itemIds.get("skullowner"));
         }
      }

      if (itemIds.containsKey("skull-texture")) {
         modified = true;
         if (true) {
            itemBuilder.setTexture((String)itemIds.get("skull-texture"));
         }
      }

      if (itemIds.containsKey("item-flags")) {
         modified = true;
         if (true) {
            itemBuilder.withItemFlags(Arrays.asList(((String)itemIds.get("item-flags")).split(",")));
         }
      }

      try {
         if (itemIds.containsKey("CustomModelData")) {
            modified = true;
            if (true) {
               itemBuilder.withCustomModelData(Integer.parseInt((String)itemIds.get("CustomModelData")));
            }
         }
      } catch (NumberFormatException exception) {
      }

      if (modified) {
         itemStack = itemBuilder.build();
      }

      if (itemIds.containsKey("instrument")) {
         itemStack = CreateItemMethodes.setInstrument(itemStack, (String)itemIds.get("instrument"));
      }

      if (itemIds.containsKey("stew-effect")) {
         itemStack = CreateItemMethodes.setStewEffect(itemStack, (String)itemIds.get("stew-effect"));
      }

      if (itemIds.containsKey("potiontypes")) {
         itemStack = CreateItemMethodes.setPotionTypes(
            itemStack, Arrays.asList(((String)itemIds.get("potiontypes")).split(",")), null, itemDefinition, itemStack.getType().equals(XMaterial.SPLASH_POTION.parseMaterial())
         );
      }

      if (itemIds.containsKey("enchantments")) {
         itemStack = CreateItemMethodes.setEnchantments(itemStack, Arrays.asList(((String)itemIds.get("enchantments")).split(",")), null, itemDefinition, null);
      }

      if (itemIds.containsKey("item-flags")) {
         itemStack = new ItemBuilder(itemStack).withItemFlags(Arrays.asList(((String)itemIds.get("item-flags")).split(","))).build();
      }

      try {
         String nbt = NBTUtils.getNBT(new ItemStack(itemStack), itemIds, itemDefinition, index, true);
         if (nbt != null) {
            itemStack = CreateItemMethodes.setNBTData(itemStack, nbt, false);
         }

         if (!ServerInfo.supportsComponents() && itemIds.containsKey("CustomModelData")) {
            itemStack = plugin.versionHandler.setNBTInt(itemStack, "CustomModelData", Integer.parseInt((String)itemIds.get("CustomModelData")));
         }

         return itemStack;
      } catch (JsonParseException exception) {
         throw new ItemLoadException("Failed to parse NBTData '" + (String)itemIds.get("NBTData") + "' with reason: " + exception.getMessage());
      } catch (NumberFormatException exception) {
         throw new ItemLoadException("Failed to parse CustomModelData with value: '" + (String)itemIds.get("CustomModelData") + "'");
      }
   }

   private static String getMaterial(ItemStack itemStack) {
      try {
         return XMaterial.matchXMaterial(itemStack).name();
      } catch (IllegalArgumentException exception) {
         return itemStack.getType().name();
      }
   }

   /**
    * Serializes an item stack into a definition map.
    *
    * @param keepRawData when true the provider-name lookup and cosmetic metadata
    *     extraction are skipped and the full raw NBT is retained (the command
    *     {@code -unsafe} path); when false a clean, shared definition is produced
    */
   public static String deserialize(ItemStack itemStack, boolean keepRawData) {
      HashMap<String, String> map = new HashMap<>();
      if (!keepRawData) {
         String providerId = plugin.getItemManager().getItem(itemStack);
         if (providerId != null) {
            map.put("material", providerId);
            return map.entrySet().stream().map(entry -> (String)entry.getKey() + ":" + (String)entry.getValue()).collect(Collectors.joining(" "));
         }
      }

      map.put("material", itemStack.getType().name());
      if (itemStack.hasItemMeta() && !keepRawData) {
         ItemMeta itemMeta = itemStack.getItemMeta();
         if (itemMeta.hasDisplayName()) {
            map.put("name", itemMeta.getDisplayName());
         }

         if (itemMeta.hasLore()) {
            StringBuilder builder = new StringBuilder();

            for (int lineIndex = 0; lineIndex < itemMeta.getLore().size(); lineIndex++) {
               if (lineIndex != 0) {
                  builder.append("\\n");
               }

               builder.append((String)itemMeta.getLore().get(lineIndex));
            }

            map.put("lore", builder.toString());
         }

         if (itemMeta instanceof SkullMeta) {
            SkullMeta skullMeta = (SkullMeta)itemMeta;
            if (SkullUtil.hasSkullOwner(skullMeta)) {
               map.put("skullowner", skullMeta.getOwner());
            } else {
               String skullTexture = SkullUtil.getSkullTexture(skullMeta);
               if (skullTexture != null) {
                  map.put("skull-texture", skullTexture);
               }

               if (skullMeta.hasOwner()) {
                  map.put("skullowner", skullMeta.getOwner());
               }
            }
         }

         if (plugin.version >= 114 && itemMeta instanceof SuspiciousStewMeta) {
            List<org.bukkit.potion.PotionEffect> customEffects = ((SuspiciousStewMeta)itemMeta).getCustomEffects();
            if (!customEffects.isEmpty()) {
               map.put("stew-effect", customEffects.stream().map(effect -> effect.getType().getName()).collect(Collectors.joining(",")));
            }
         }

         if (PotionTypes.canHaveEffects(itemStack)) {
            List<com.onyxshop.util.PotionTypes> potionTypes = PotionTypes.getPotionTypes(itemStack);
            if (!potionTypes.isEmpty()) {
               map.put("potiontypes", potionTypes.stream().map(Enum::name).collect(Collectors.joining(",")));
            }
         }

         List enchantKeys = plugin.enchantsProvider.getEnchantKeys(itemStack);
         if (!enchantKeys.isEmpty()) {
            map.put("enchantments", String.join(",", enchantKeys));
         }

         if (plugin.version >= 119 && itemMeta instanceof MusicInstrumentMeta) {
            map.put("instrument", ((MusicInstrumentMeta)itemMeta).getInstrument().getKey().getKey());
         }

         if (!itemMeta.getItemFlags().isEmpty()) {
            map.put("item-flags", itemMeta.getItemFlags().stream().map(Enum::name).collect(Collectors.joining(",")));
         }

         if (itemMeta.hasCustomModelData()) {
            map.put("CustomModelData", String.valueOf(itemMeta.getCustomModelData()));
         }
      }

      try {
         String rawNbt = plugin.versionHandler.getNBTDataAsString(itemStack, keepRawData);
         if (rawNbt != null) {
            String nbtText = !keepRawData ? getValidKeys(rawNbt) : rawNbt;
            if (nbtText == null) {
               throw new NullPointerException();
            }

            map.put(ServerInfo.supportsComponents() ? "components" : "NBTData", nbtText);
         }
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to parse nbt from item, skipping...");
         exception.printStackTrace();
      }

      return map.entrySet().stream().map(entry -> (String)entry.getKey() + ":" + (String)entry.getValue()).collect(Collectors.joining(" "));
   }

   /**
    * Drops keys that are already represented as dedicated definition options
    * (name, lore, potion, effects, ...), keeping unknown NBT/component data.
    */
   private static String getValidKeys(String nbtText) throws ParseException {
      try {
         Object tag = parseTag(nbtText);

         for (String key : getKeys(tag)) {
            if (key.equalsIgnoreCase("display")
               || key.equalsIgnoreCase("Potion")
               || key.equalsIgnoreCase("SkullOwner")
               || key.equalsIgnoreCase("Effects")
               || allKeys.contains(key)) {
               remove(tag, key);
            }
         }

         return tag.toString();
      } catch (Exception exception) {
         JSONObject jsonObject = JsonUtil.parseJson(nbtText);
         ArrayList keysToRemove = new ArrayList();

         for (Object key : jsonObject.keySet()) {
            if (((String)key).equalsIgnoreCase("display")
               || ((String)key).equalsIgnoreCase("Potion")
               || ((String)key).equalsIgnoreCase("SkullOwner")
               || ((String)key).equalsIgnoreCase("Effects")
               || allKeys.contains(key)) {
               keysToRemove.add((String)key);
            }
         }

         keysToRemove.forEach(jsonObject::remove);
         return jsonObject.toString();
      }
   }

   private static Object parseTag(String nbtText) throws ClassNotFoundException, NoSuchMethodException, IllegalAccessException, InvocationTargetException {
      Class parserClass = Class.forName(
         plugin.version > 116 ? "net.minecraft.nbt.MojangsonParser" : "net.minecraft.server." + ServerInfo.getVersion().name() + ".MojangsonParser"
      );
      Method method = parserClass.getDeclaredMethod(plugin.version > 117 ? "a" : "parse", String.class);
      method.setAccessible(true);
      return method.invoke(parserClass, nbtText);
   }

   private static Set<String> getKeys(Object nbtTag) throws NoSuchFieldException , IllegalAccessException{
      Field field = nbtTag.getClass().getDeclaredField(plugin.version > 116 ? "x" : "map");
      field.setAccessible(true);
      return ((Map)field.get(nbtTag)).keySet();
   }

   private static void remove(Object nbtTag, String key) throws NoSuchMethodException , IllegalAccessException, InvocationTargetException{
      Method method = nbtTag.getClass().getDeclaredMethod(plugin.version > 117 ? "r" : "remove", String.class);
      method.setAccessible(true);
      method.invoke(nbtTag, key);
   }
}
