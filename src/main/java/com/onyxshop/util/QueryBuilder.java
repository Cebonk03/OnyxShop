package com.onyxshop.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.objects.shops.types.RotatingShop;
import com.onyxshop.providers.EnchantsProvider;
import com.onyxshop.providers.RotatingShopProvider;
import com.onyxshop.providers.enchantments.SimpleEnchantment;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/**
 * Search index over loaded shop items, keyed both by material type and by
 * display name (including enchantment and potion suffixes). Built once by
 * {@link #reload()} and refreshed per shop by {@link #rotate}.
 *
 * <p>Query methods return fresh {@link LinkedList} copies, so callers may mutate
 * the result. Rebuilds, rotations and queries may run on different threads
 * (rotation on the server/region thread, search on the async pool), so every
 * method that touches the index is synchronized on this instance. Search-related
 * config keys ({@code menus.search.*}) are read on reload only.</p>
 */
public class QueryBuilder {
   private final OnyxShop plugin;
   private final Map<String, List<ShopItem>> itemsByType = new HashMap<>();
   private final Map<String, List<ShopItem>> itemsByName = new TreeMap<>();
   private List<String> bannedShops = new ArrayList<>();
   private boolean includeHidden = false;

   public QueryBuilder(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public synchronized void reload() {
      if (!this.itemsByType.isEmpty()) {
         this.itemsByType.clear();
      }

      if (!this.itemsByName.isEmpty()) {
         this.itemsByName.clear();
      }

      if (this.plugin.shopSearch) {
         this.bannedShops = ConfigManager.getGui().getStringList("menus.search.excluded-shops");
         this.includeHidden = ConfigManager.getGui().getBoolean("menus.search.include-hidden-shops");
         this.cacheItemsByType();
         this.cacheItemsByName();
      }
   }

   /** Re-indexes one rotating shop's items after a rotation. */
   public synchronized void rotate(RotatingShopProvider rotatingShopProvider) {
      this.itemsByType.values().forEach(entry -> entry.removeIf(element -> element.section.equals(rotatingShopProvider.getSection())));
      this.itemsByName.values().forEach(entry -> entry.removeIf(element -> element.section.equals(rotatingShopProvider.getSection())));
      if (!this.bannedShops.contains(rotatingShopProvider.getSection()) && (this.includeHidden || !rotatingShopProvider.isHidden())) {
         for (ShopItem shopItem : rotatingShopProvider.getItemsInRotation()) {
            String shopId = shopItem.getShopItem().getType().name();
            this.itemsByType.computeIfAbsent(shopId, key -> new ArrayList<>()).add(shopItem);
            this.itemsByName.computeIfAbsent(shopItem.getDisplayname().toLowerCase(Locale.ENGLISH), key -> new ArrayList<>()).add(shopItem);
         }
      }
   }

   private void cacheItemsByType() {
      for (String sectionName : this.plugin.getShopSections().stream().filter(element -> !this.bannedShops.contains(element)).collect(Collectors.toList())) {
         ShopSection section = this.plugin.getSection(sectionName);
         if ((section.getType() != ShopType.ROTATING || ((RotatingShop)section).getItemsInRotation() != null)
            && (this.includeHidden || !section.isHidden())
            && !this.bannedShops.contains(section.getSection())) {
            for (ShopItem shopItem : section.getType() == ShopType.ROTATING ? ((RotatingShop)section).getItemsInRotation() : section.getShopItems()) {
               if (!shopItem.hasItemError() && !shopItem.isDisplayItem()) {
                  String shopId = shopItem.getShopItem().getType().name();
                  List itemsForType = this.itemsByType.computeIfAbsent(shopId, key -> new ArrayList<>());
                  itemsForType.add(shopItem);
               }
            }
         }
      }
   }

   private void cacheItemsByName() {
      for (String sectionName : this.plugin.getShopSections().stream().filter(element -> !this.bannedShops.contains(element)).collect(Collectors.toList())) {
         ShopSection section = this.plugin.getSection(sectionName);
         if ((section.getType() != ShopType.ROTATING || ((RotatingShop)section).getItemsInRotation() != null)
            && (this.includeHidden || !section.isHidden())
            && !this.bannedShops.contains(section.getSection())) {
            for (ShopItem shopItem : section.getType() == ShopType.ROTATING ? ((RotatingShop)section).getItemsInRotation() : section.getShopItems()) {
               if (!shopItem.hasItemError() && !shopItem.isDisplayItem()) {
                  String itemNameKey = shopItem.getDisplayname().toLowerCase(Locale.ENGLISH);
                  List itemsForName = this.itemsByName.computeIfAbsent(itemNameKey, key -> new ArrayList<>());
                  itemsForName.add(shopItem);
                  ItemStack itemStack = shopItem.getShopItem();
                  if (this.plugin.versionHandler.hasData(itemStack, NBTMaps.ENCHANTMENTS.getTag())
                     || this.plugin.versionHandler.hasData(itemStack, NBTMaps.STORED_ENCHANTMENTS.getTag())) {
                     for (SimpleEnchantment simpleEnchantment : OnyxShop.getInstance().enchantsProvider.getEnchantsOfItem(itemStack)) {
                        if (simpleEnchantment.getProvider() == EnchantsProvider.Provider.VANILLA) {
                           for (String enchantmentName : XEnchantment.matchXEnchantment((Enchantment)simpleEnchantment.getEnchant()).getNames(itemStack)) {
                              List enchantmentItems = this.itemsByName
                                 .computeIfAbsent(enchantmentName.toLowerCase(Locale.ENGLISH) + " " + simpleEnchantment.getLvl(), key -> new ArrayList<>());
                              enchantmentItems.add(shopItem);
                           }
                        } else {
                           List enchantmentItems = this.itemsByName
                              .computeIfAbsent(simpleEnchantment.getName().toLowerCase(Locale.ENGLISH) + " " + simpleEnchantment.getLvl(), key -> new ArrayList<>());
                           enchantmentItems.add(shopItem);
                        }
                     }
                  }

                  if (this.plugin.versionHandler.hasData(itemStack, NBTMaps.BASE_POTION.getTag().split("::")[0])) {
                     for (PotionTypes potionTypes : PotionTypes.getPotionTypes(itemStack)) {
                        for (String potionName : potionTypes.getNames(itemStack)) {
                           List potionItems = this.itemsByName.computeIfAbsent(potionName.toLowerCase(Locale.ENGLISH), key -> new ArrayList<>());
                           potionItems.add(shopItem);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /**
    * Returns items whose display name contains any of the query terms. One item is indexed under
    * its display-name key and under every enchantment/potion alias key, so a multi-key match must
    * be de-duplicated before it reaches the result pages.
    */
   public synchronized LinkedList<ShopItem> queryByName(String name) {
      name = name.toLowerCase(Locale.ENGLISH);
      LinkedHashSet<ShopItem> matches = new LinkedHashSet<>();
      String[] terms = name.split(" ");

      for (Entry entry : this.itemsByName.entrySet()) {
         if (terms.length == 1 ? ((String)entry.getKey()).contains(name) : Arrays.stream(terms).anyMatch(element -> ((String)entry.getKey()).contains(element))) {
            matches.addAll((Collection)entry.getValue());
         }
      }

      return new LinkedList<>(matches);
   }

   /** Returns items whose material type name contains any of the query terms. */
   public synchronized LinkedList<ShopItem> queryByType(String type) {
      type = type.toUpperCase(Locale.ENGLISH);
      LinkedList matches = new LinkedList();
      String[] terms = type.split(" ");

      for (Entry entry : this.itemsByType.entrySet()) {
         if (terms.length == 1 ? ((String)entry.getKey()).contains(type) : Arrays.stream(terms).anyMatch(element -> ((String)entry.getKey()).contains(element))) {
            matches.addAll((Collection)entry.getValue());
         }
      }

      return matches;
   }
}
