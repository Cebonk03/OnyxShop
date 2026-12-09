package com.onyxshop.objects.prices;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.providers.priceModifiers.Modifiers;
import com.onyxshop.providers.priceModifiers.PriceModifier;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.NBTMaps;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Multi-currency sell pricing, pricing each economy type separately and optionally applying
 * dynamic stock scaling and damaged/enchanted item adjustments. Loaded from config during
 * item construction, then read-only.
 */
public class AdvancedSellPrice {
   private final Map<EcoType, Double> sellPrices = new LinkedHashMap<>();
   private final String section;
   private final String itemLoc;
   private final String itemPath;
   private final boolean all;
   private boolean dynamicPricing;
   private int stackSize;
   private final boolean allowDamaged;
   private final double damagedPriceDifference;
   private final boolean enchantedVariants;
   private ItemStack baseItem;

   public AdvancedSellPrice(ShopItem shopItem) {
      this.itemLoc = shopItem.itemLoc;
      this.section = shopItem.section;
      this.itemPath = shopItem.getItemPath();
      this.stackSize = shopItem.getStackSize();
      this.dynamicPricing = shopItem.isDynamicPricing();
      this.all = ConfigManager.getShop(this.section).getBoolean(this.getItemLoc() + ".sell-prices.give-all");
      this.allowDamaged = shopItem.allowDamaged();
      this.damagedPriceDifference = shopItem.getDamagedPriceDifference();
      this.enchantedVariants = shopItem.isEnchantedVariants();
   }

   public void init(ShopItem shopItem) throws ItemLoadException {
      this.stackSize = shopItem.getStackSize();
      this.dynamicPricing = shopItem.isDynamicPricing();
      this.baseItem = shopItem.getItemToGive();
      this.initSellPrices(shopItem);
   }

   public List<EcoType> getTypes() {
      return new ArrayList<>(this.sellPrices.keySet());
   }

   public boolean isAll() {
      return this.all;
   }

   public String getItemPath() {
      return this.itemPath;
   }

   private void initSellPrices(ShopItem shopItem) throws ItemLoadException {
      List stringList = ConfigManager.getShop(this.section).getStringList(this.getItemLoc() + ".sell-prices.prices");

      for (int size = 0; size < stringList.size(); size++) {
         String template = (String)stringList.get(size);

         try {
            String sectionId = shopItem.section + "." + (shopItem.rotates() ? "" : "pages.") + shopItem.itemLoc;
            EcoType ecoType = OnyxShop.getInstance().getEcoHandler().getEcoType(sectionId + ".sell-prices.prices", template.split("::")[0], size);
            if (ecoType != null) {
               double amount = Double.parseDouble(template.split("::")[1]);
               if (!(amount < 0.0)) {
                  this.sellPrices.put(ecoType, amount / this.stackSize);
                  if (ChatUtil.hasRGB(OnyxShop.getInstance().getEcoHandler().getEcon(ecoType).getPlural())
                     || ChatUtil.hasRGB(OnyxShop.getInstance().getEcoHandler().getEcon(ecoType).getSingular())) {
                     shopItem.rgb = true;
                  }
               }
            }
         } catch (ArrayIndexOutOfBoundsException | NumberFormatException exception) {
            if (stringList.size() == 1 && size == stringList.size() - 1) {
               throw new ItemLoadException(Lang.SELL_VALUE_WRONG.get());
            }

            SendMessage.warnMessage(Lang.INVALID_SELL_PRICE.get().replace("%price%", template));
            SendMessage.errorShops(this.section, this.itemLoc);
         }
      }
   }

   public boolean isSellAble() {
      return !this.sellPrices.isEmpty();
   }

   public double getFirstPrice() {
      return this.sellPrices.get(this.getTypes().get(0));
   }

   public double getFirstPrice(Player player, int price, Modifiers modifiers, boolean useCachedStock) {
      return this.getSellPrice(this.getTypes().get(0), player, price, modifiers, useCachedStock);
   }

   public Map<EcoType, Double> getSellPrices() {
      return this.sellPrices
         .entrySet()
         .stream()
         .collect(Collectors.toMap(Entry::getKey, entry -> (Double)entry.getValue() * this.stackSize, (element, value) -> element, LinkedHashMap::new));
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, int value) {
      return this.getSellPrices(ecoType, value, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, int value, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(Collectors.toMap(Entry::getKey, entry -> this.getSellPrice((EcoType)entry.getKey(), value, useCachedStock), (element, duplicate) -> element, LinkedHashMap::new));
   }

   private double getSellPrice(EcoType ecoType, int price, boolean useCachedStock) {
      double amount = this.sellPrices.get(ecoType);
      return this.dynamicPricing && amount > 0.0
         ? OnyxShop.getInstance().round(ecoType, OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, amount, price, 0, useCachedStock))
         : amount * price;
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, ItemStack itemStack) {
      return this.getSellPrices(ecoType, itemStack, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, ItemStack itemStack, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(Collectors.toMap(Entry::getKey, entry -> this.getSellPrice((EcoType)entry.getKey(), itemStack, useCachedStock), (element, value) -> element, LinkedHashMap::new));
   }

   private double getSellPrice(EcoType ecoType, ItemStack itemStack, boolean useCachedStock) {
      double price = this.sellPrices.get(ecoType);
      price = itemStack.getType().equals(XMaterial.SPAWNER.parseMaterial())
         ? OnyxShop.getInstance().getSpawnerManager().getProvider().getSpawnerSellPrice(itemStack, price)
         : price;
      if (this.dynamicPricing && price > 0.0) {
         double sellPrice = OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, price, itemStack.getAmount(), 0, useCachedStock);
         return OnyxShop.getInstance().round(ecoType, this.getItemSellPrice(sellPrice, itemStack));
      } else {
         return OnyxShop.getInstance().round(ecoType, this.getItemSellPrice(price * itemStack.getAmount(), itemStack));
      }
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, ItemStack itemStack, int value, int alreadySold) {
      return this.getSellPrices(ecoType, itemStack, value, alreadySold, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, ItemStack itemStack, int value, int alreadySold, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(
            Collectors.toMap(
               Entry::getKey, entry -> this.getSellPrice((EcoType)entry.getKey(), itemStack, value, alreadySold, useCachedStock), (element, duplicate) -> element, LinkedHashMap::new
            )
         );
   }

   private double getSellPrice(EcoType ecoType, ItemStack itemStack, int price, int value, boolean useCachedStock) {
      double amount = this.sellPrices.get(ecoType);
      amount = itemStack.getType().equals(XMaterial.SPAWNER.parseMaterial())
         ? OnyxShop.getInstance().getSpawnerManager().getProvider().getSpawnerSellPrice(itemStack, amount)
         : amount;
      if (this.dynamicPricing && amount > 0.0) {
         double sellPrice = OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, amount, price, value, useCachedStock);
         return OnyxShop.getInstance().round(ecoType, this.getItemSellPrice(sellPrice, this.getPricedStack(itemStack, price)));
      } else {
         return OnyxShop.getInstance().round(ecoType, this.getItemSellPrice(amount * price, this.getPricedStack(itemStack, price)));
      }
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, int value, Modifiers modifiers) {
      return this.getSellPrices(ecoType, player, value, modifiers, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, int value, Modifiers modifiers, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(
            Collectors.toMap(
               Entry::getKey, entry -> this.getSellPrice((EcoType)entry.getKey(), player, value, modifiers, useCachedStock), (element, duplicate) -> element, LinkedHashMap::new
            )
         );
   }

   private double getSellPrice(EcoType ecoType, Player player, int price, Modifiers modifiers, boolean useCachedStock) {
      double amount = this.sellPrices.get(ecoType);
      if (this.dynamicPricing && amount > 0.0) {
         double sellPrice = OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, amount, price, 0, useCachedStock);
         return this.getPlayerSellPrice(player, ecoType, sellPrice, modifiers);
      } else {
         return this.getPlayerSellPrice(player, ecoType, amount * price, modifiers);
      }
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, ItemStack itemStack, Modifiers modifiers) {
      return this.getSellPrices(ecoType, player, itemStack, modifiers, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, ItemStack itemStack, Modifiers modifiers, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(
            Collectors.toMap(
               Entry::getKey, entry -> this.getSellPrice((EcoType)entry.getKey(), player, itemStack, modifiers, useCachedStock), (element, value) -> element, LinkedHashMap::new
            )
         );
   }

   private double getSellPrice(EcoType ecoType, Player player, ItemStack itemStack, Modifiers modifiers, boolean useCachedStock) {
      double price = this.sellPrices.get(ecoType);
      price = itemStack.getType().equals(XMaterial.SPAWNER.parseMaterial())
         ? OnyxShop.getInstance().getSpawnerManager().getProvider().getSpawnerSellPrice(itemStack, price)
         : price;
      if (this.dynamicPricing && price > 0.0) {
         double sellPrice = OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, price, itemStack.getAmount(), 0, useCachedStock);
         return this.getPlayerSellPrice(player, ecoType, this.getItemSellPrice(sellPrice, itemStack), modifiers);
      } else {
         return this.getPlayerSellPrice(player, ecoType, this.getItemSellPrice(price * itemStack.getAmount(), itemStack), modifiers);
      }
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, ItemStack itemStack, int value, int alreadySold, Modifiers modifiers) {
      return this.getSellPrices(ecoType, player, itemStack, value, alreadySold, modifiers, false);
   }

   public Map<EcoType, Double> getSellPrices(EcoType ecoType, Player player, ItemStack itemStack, int value, int alreadySold, Modifiers modifiers, boolean useCachedStock) {
      return this.sellPrices
         .entrySet()
         .stream()
         .filter(entry -> ecoType == null || ecoType.equals(entry.getKey()))
         .collect(
            Collectors.toMap(
               Entry::getKey,
               entry -> this.getSellPrice((EcoType)entry.getKey(), player, itemStack, value, alreadySold, modifiers, useCachedStock),
               (element, duplicate) -> element,
               LinkedHashMap::new
            )
         );
   }

   private double getSellPrice(EcoType ecoType, Player player, ItemStack itemStack, int price, int value, Modifiers modifiers, boolean useCachedStock) {
      double amount = this.sellPrices.get(ecoType);
      amount = itemStack.getType().equals(XMaterial.SPAWNER.parseMaterial())
         ? OnyxShop.getInstance().getSpawnerManager().getProvider().getSpawnerSellPrice(itemStack, amount)
         : amount;
      if (this.dynamicPricing && amount > 0.0) {
         double sellPrice = OnyxShop.getInstance().getDynamicPricingProvider().getSellPrice(this.itemPath, amount, price, value, useCachedStock);
         return this.getPlayerSellPrice(player, ecoType, this.getItemSellPrice(sellPrice, this.getPricedStack(itemStack, price)), modifiers);
      } else {
         return this.getPlayerSellPrice(player, ecoType, this.getItemSellPrice(amount * price, this.getPricedStack(itemStack, price)), modifiers);
      }
   }

   public Map<EcoType, Double> getSellPricesRaw(int value) {
      return this.sellPrices
         .entrySet()
         .stream()
         .collect(Collectors.toMap(Entry::getKey, entry -> (Double)entry.getValue() * value, (element, duplicate) -> element, LinkedHashMap::new));
   }

   public String formatSellPrices(String template) {
      String currentColor = ChatColor.RESET.toString();
      if (template != null) {
         currentColor = ChatUtil.getLastColor(template.split("%sellPrice%")[0]);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices();
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(currentColor).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get().getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(currentColor).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get().getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPrices(String type, EcoType ecoType, int value) {
      return this.formatSellPrices(type, ecoType, value, false);
   }

   public String formatSellPrices(String type, EcoType ecoType, int value, boolean useCachedStock) {
      String template = ChatColor.RESET.toString();
      if (type != null) {
         template = ChatUtil.getLastColor(type);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices(ecoType, value, useCachedStock);
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get().getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get().getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPrices(String type, EcoType ecoType, ItemStack itemStack) {
      return this.formatSellPrices(type, ecoType, itemStack, false);
   }

   public String formatSellPrices(String type, EcoType ecoType, ItemStack itemStack, boolean useCachedStock) {
      String template = ChatColor.RESET.toString();
      if (type != null) {
         template = ChatUtil.getLastColor(type);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices(ecoType, itemStack, useCachedStock);
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get().getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get().getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, int value, Modifiers modifiers) {
      return this.formatSellPrices(type, ecoType, player, value, modifiers, false);
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, int value, Modifiers modifiers, boolean useCachedStock) {
      String template = ChatColor.RESET.toString();
      if (type != null) {
         template = ChatUtil.getLastColor(type);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices(ecoType, player, value, modifiers, useCachedStock);
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get(player).getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get(player).getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, ItemStack itemStack, Modifiers modifiers) {
      return this.formatSellPrices(type, ecoType, player, itemStack, modifiers, false);
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, ItemStack itemStack, Modifiers modifiers, boolean useCachedStock) {
      String template = ChatColor.RESET.toString();
      if (type != null) {
         template = ChatUtil.getLastColor(type);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices(ecoType, player, itemStack, modifiers, useCachedStock);
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get(player).getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get(player).getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, ItemStack itemStack, int value, int alreadySold, Modifiers modifiers) {
      return this.formatSellPrices(type, ecoType, player, itemStack, value, alreadySold, modifiers, false);
   }

   public String formatSellPrices(String type, EcoType ecoType, Player player, ItemStack itemStack, int value, int alreadySold, Modifiers modifiers, boolean useCachedStock) {
      String template = ChatColor.RESET.toString();
      if (type != null) {
         template = ChatUtil.getLastColor(type);
      }

      Map<EcoType, Double> sellPrices = this.getSellPrices(ecoType, player, itemStack, value, alreadySold, modifiers, useCachedStock);
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get(player).getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(template).append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get(player).getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get(player).getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   public String formatSellPricesRaw(int value) {
      Map<EcoType, Double> sellPrices = this.getSellPrices();
      StringBuilder builder = new StringBuilder();
      int size = sellPrices.size();

      for (Entry entry : sellPrices.entrySet()) {
         if (size == 1) {
            if (sellPrices.size() == 1) {
               return OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue());
            }

            builder.append(this.all ? Lang.AND_PRICE_SEPARATOR_LONG.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_LONG.get().getLegacy());
         } else {
            if (size != sellPrices.size()) {
               builder.append(this.all ? Lang.AND_PRICE_SEPARATOR_SHORT.get().getLegacy() : Lang.OR_PRICE_SEPARATOR_SHORT.get().getLegacy());
            }

            size--;
         }

         builder.append(OnyxShop.getInstance().formatPrice((EcoType)entry.getKey(), (Double)entry.getValue()));
      }

      return builder.toString();
   }

   private double getPlayerSellPrice(Player player, EcoType ecoType, double price, Modifiers modifiers) {
      if (modifiers != null) {
         for (PriceModifier priceModifier : modifiers) {
            price = priceModifier.modify(player, price);
         }
      }

      if (OnyxShop.getInstance().multipliers && OnyxShop.getInstance().hasMultiplier(this.section)) {
         price = CalculateAmount.calculateMultiplier(player, this.section, price);
      }

      return OnyxShop.getInstance().getEcoHandler().getEcon(ecoType).round(price);
   }

   private double getItemSellPrice(double price, ItemStack itemStack) {
      if (this.allowDamaged && itemStack.getType().getMaxDurability() > 0) {
         Integer nbtInt = OnyxShop.getInstance().versionHandler.getNBTInt(itemStack, NBTMaps.DAMAGE.getTag());
         if (nbtInt != null && nbtInt > 0) {
            short maxDurability = itemStack.getType().getMaxDurability();
            double amount = (double)(maxDurability - nbtInt) / maxDurability;
            price = price * amount * this.damagedPriceDifference;
         }
      }

      if (this.enchantedVariants) {
         int amount = Math.max(1, itemStack.getAmount());
         price += OnyxShop.getInstance().getEnchantCostManager().getEnchantAddition(itemStack, this.baseItem, price / amount) * amount;
      }

      return price;
   }

   private ItemStack getPricedStack(ItemStack itemStack, int amount) {
      // Only `amount` items are being sold. The enchantment bonus is computed per item from the
      // stack size, so pricing the full stack overpays every partial-stack sale. A zero amount
      // must stay zero; returning the full stack lets flat enchant/durability math overpay.
      if (amount >= itemStack.getAmount()) {
         return itemStack;
      }

      ItemStack pricedStack = new ItemStack(itemStack);
      pricedStack.setAmount(Math.max(0, amount));
      return pricedStack;
   }

   private String getItemLoc() {
      String[] itemIds = this.itemPath.split("\\.", 2);
      return (OnyxShop.getInstance().getShopType(itemIds[0]) == ShopType.CATEGORY ? "pages." : "") + itemIds[1];
   }
}
