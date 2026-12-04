package com.onyxshop.methodes;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import com.onyxshop.util.exceptions.ConfigSaveException;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.files.Translatable;
import com.onyxshop.files.config.Config;
import com.onyxshop.inventorys.editor.items.AvailableActions;
import com.onyxshop.inventorys.editor.items.AvailableOptions;
import com.onyxshop.inventorys.editor.items.ChooseValue;
import com.onyxshop.inventorys.editor.items.ConclusionScreen;
import com.onyxshop.inventorys.editor.items.DynamicPricingOptions;
import com.onyxshop.inventorys.editor.items.FireworkOptions;
import com.onyxshop.inventorys.editor.items.IndexChooser;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.shops.types.ShopCategory;
import com.onyxshop.providers.enchantments.SimpleEnchantment;
import com.onyxshop.util.AnvilGUI;
import com.onyxshop.util.ConvFactory;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.PotionTypes;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;

/**
 * GUI state and persistence for the in-game shop item editor: renders the option/action menus
 * and writes the player's choices back to the shop configuration. Holds only the plugin
 * reference and a stateless converter factory, so it is safe to share; all inventory work runs
 * on the server thread.
 */
public class ItemEditor {
   private final ConvFactory convFactory = new ConvFactory();
   private final OnyxShop plugin;
   public final List<String> allListKeys = Arrays.asList(
      "enchantments", "potiontypes", "buy-commands", "sell-commands", "recipes", "lore", "displaylore", "colors", "fade-colors"
   );

   public ItemEditor(OnyxShop plugin) {
      this.plugin = plugin;
   }

   public ItemStack getSelectedItem(ShopItem shopItem) {
      ItemStack itemStack = new ItemStack(shopItem.getShopItem());
      if (!shopItem.hasItemError() && !shopItem.isDisplayItem()) {
         ArrayList priceLore = new ArrayList();
         priceLore.add(Lang.BUY_PRICE.get().getLegacy().replace("%amounttopay%", this.plugin.formatPrice(shopItem.getEcoType(), shopItem.getBuyPrice())));
         priceLore.add(Lang.SELL_PRICE.get().getLegacy().replace("%amounttopay%", this.plugin.formatPrice(shopItem.getEcoType(), shopItem.getSellPrice())));
         ItemMeta itemMeta = itemStack.getItemMeta();
         itemMeta.setLore(priceLore);
         itemStack.setItemMeta(itemMeta);
      }

      return itemStack;
   }

   public void saveFireworkOptions(Inventory inventory) {
      boolean changed = false;
      String shopSection = ((FireworkOptions)inventory.getHolder()).getItem().section;
      String itemLoc = ((FireworkOptions)inventory.getHolder()).getItem().itemLoc;
      int duration = Integer.parseInt(this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(0), "value"));
      if (duration != ConfigManager.getShop(shopSection).getInt("pages." + itemLoc + ".duration", 1)) {
         ConfigManager.getShop(shopSection).set("pages." + itemLoc + ".duration", duration);
         changed = true;
      }

      boolean flicker = Boolean.parseBoolean(this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(3), "value"));
      if (flicker != ConfigManager.getShop(shopSection).getBoolean("pages." + itemLoc + ".flicker")) {
         ConfigManager.getShop(shopSection).set("pages." + itemLoc + ".flicker", flicker);
         changed = true;
      }

      boolean trail = Boolean.parseBoolean(this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(4), "value"));
      if (trail != ConfigManager.getShop(shopSection).getBoolean("pages." + itemLoc + ".trail")) {
         ConfigManager.getShop(shopSection).set("pages." + itemLoc + ".trail", trail);
         changed = true;
      }

      String shape = this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(5), "value");
      if (!shape.equals(ConfigManager.getShop(shopSection).getString("pages." + itemLoc + ".shape", "BALL"))) {
         ConfigManager.getShop(shopSection).set("pages." + itemLoc + ".shape", shape);
         changed = true;
      }

      if (changed) {
         ConfigManager.saveShop(shopSection);
         this.plugin.getSection(shopSection).reloadItem(shopSection + "." + itemLoc);
      }
   }

   public void saveDynamicPricingOptions(Inventory inventory) {
      boolean changed = false;
      String shopSection = ((DynamicPricingOptions)inventory.getHolder()).getItem().section;
      String itemLoc = ((DynamicPricingOptions)inventory.getHolder()).getItem().itemLoc;
      boolean dynamicPricingEnabled = Boolean.parseBoolean(this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(0), "value"));
      if (dynamicPricingEnabled != ConfigManager.getShop(shopSection).getBoolean("pages." + itemLoc + "." + ItemEditor.Option.DYNAMIC_PRICING_ENABLE.getKey(), this.plugin.dynamicPricing)
         )
       {
         ConfigManager.getShop(shopSection).set("pages." + itemLoc + "." + ItemEditor.Option.DYNAMIC_PRICING_ENABLE.getKey(), dynamicPricingEnabled);
         changed = true;
      }

      if (changed) {
         ConfigManager.saveShop(shopSection);
         this.plugin.getSection(shopSection).reloadItem(shopSection + "." + itemLoc);
      }
   }

   public void saveUnsavedOptions(Inventory inventory) {
      boolean changed = false;
      ShopItem shopItem = ((AvailableOptions)inventory.getHolder()).getItem();
      boolean enchantmentGlintEnabled = Boolean.parseBoolean(this.plugin.versionHandler.getOnyxNbtString(inventory.getItem(10), "value"));
      if (enchantmentGlintEnabled != ConfigManager.getShop(shopItem.section).getBoolean("pages." + shopItem.itemLoc + ".enchantment-glint")) {
         ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + ".enchantment-glint", enchantmentGlintEnabled);
         changed = true;
      }

      if (changed) {
         ConfigManager.saveShop(shopItem.section);
         this.plugin.getSection(shopItem.section).reloadItem(shopItem.getItemPath());
      }
   }

   public ItemStack toggleOption(String currentValue, ItemEditor.Option option) {
      ItemStack itemStack = null;
      switch (option) {
         case ENCHANTMENT_GLINT:
            currentValue = currentValue.equals("true") ? "false" : "true";
            ItemBuilder itemBuilder = new ItemBuilder(currentValue.equals("true") ? XMaterial.ENCHANTED_BOOK.parseItem() : XMaterial.BOOK.parseItem())
               .withDisplayName(Lang.TOGGLE_OPTION_OF_ITEM.get().replace("%option%", option.getName()))
               .withCLore(
                  Collections.singletonList(
                     Lang.CURRENT_VALUE
                        .get()
                        .replace("%option%", option.getName())
                        .builder()
                        .append(currentValue.equals("true") ? ChatColor.GREEN + currentValue : ChatColor.RED + currentValue)
                        .build()
                  )
               );
            itemStack = itemBuilder.build();
            break;
         case FIREWORK_DURATION:
            currentValue = String.valueOf(currentValue.equals("1") ? 2 : (currentValue.equals("2") ? 3 : 1));
            ItemBuilder durationBuilder = new ItemBuilder(XMaterial.GUNPOWDER.parseItem())
               .withDisplayName(Lang.TOGGLE_OPTION_OF_ITEM.get().replace("%option%", option.getName()))
               .withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", option.getName()) + ChatColor.GREEN + currentValue)
               .setAmount(Integer.parseInt((String)currentValue));
            itemStack = durationBuilder.build();
            break;
         case FIREWORK_FLICKER:
            currentValue = currentValue.equals("true") ? "false" : "true";
            ItemBuilder flickerBuilder = new ItemBuilder(currentValue.equals("true") ? XMaterial.GLOWSTONE_DUST.parseItem() : XMaterial.GUNPOWDER.parseItem())
               .withDisplayName(Lang.TOGGLE_OPTION_OF_ITEM.get().replace("%option%", option.getName()))
               .withCLore(
                  Collections.singletonList(
                     Lang.CURRENT_VALUE
                        .get()
                        .replace("%option%", option.getName())
                        .builder()
                        .append(currentValue.equals("true") ? ChatColor.GREEN + currentValue : ChatColor.RED + currentValue)
                        .build()
                  )
               );
            itemStack = flickerBuilder.build();
            break;
         case FIREWORK_TRAIL:
            currentValue = currentValue.equals("true") ? "false" : "true";
            ItemBuilder trailBuilder = new ItemBuilder(currentValue.equals("true") ? XMaterial.DIAMOND_BLOCK.parseItem() : XMaterial.DIAMOND.parseItem())
               .withDisplayName(Lang.TOGGLE_OPTION_OF_ITEM.get().replace("%option%", option.getName()))
               .withCLore(
                  Collections.singletonList(
                     Lang.CURRENT_VALUE
                        .get()
                        .replace("%option%", option.getName())
                        .builder()
                        .append(currentValue.equals("true") ? ChatColor.GREEN + currentValue : ChatColor.RED + currentValue)
                        .build()
                  )
               );
            itemStack = trailBuilder.build();
            break;
         case FIREWORK_SHAPE:
            currentValue = currentValue.equalsIgnoreCase("BALL_LARGE")
               ? "STAR"
               : (
                  currentValue.equalsIgnoreCase("STAR")
                     ? "BURST"
                     : (currentValue.equalsIgnoreCase("BURST") ? "CREEPER" : (currentValue.equalsIgnoreCase("CREEPER") ? "BALL" : "BALL_LARGE"))
               );
            ItemBuilder shapeBuilder = new ItemBuilder(
                  currentValue.equalsIgnoreCase("BALL_LARGE")
                     ? XMaterial.FIRE_CHARGE.parseItem()
                     : (
                        currentValue.equalsIgnoreCase("STAR")
                           ? XMaterial.GOLD_NUGGET.parseItem()
                           : (
                              currentValue.equalsIgnoreCase("BURST")
                                 ? XMaterial.FEATHER.parseItem()
                                 : (currentValue.equalsIgnoreCase("CREEPER") ? XMaterial.CREEPER_HEAD.parseItem() : XMaterial.FIREWORK_STAR.parseItem())
                           )
                     )
               )
               .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", option.getName()))
               .withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", option.getName()) + ChatColor.GREEN + currentValue);
            itemStack = shapeBuilder.build();
            break;
         case DYNAMIC_PRICING_ENABLE:
            currentValue = currentValue.equals("true") ? "false" : "true";
            ItemBuilder pricingToggleBuilder = new ItemBuilder(XMaterial.LEVER.parseItem())
               .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_DYNAMIC_PRICING_ENABLE.get()))
               .withCLore(
                  Collections.singletonList(
                     Lang.CURRENT_VALUE
                        .get()
                        .replace("%option%", Lang.OPTION_DYNAMIC_PRICING.get())
                        .builder()
                        .append(currentValue.equals("true") ? ChatColor.GREEN + currentValue : ChatColor.RED + currentValue)
                        .build()
                  )
               );
            if (currentValue.equals("true")) {
               pricingToggleBuilder.withEnchantGlint();
            }

            itemStack = pricingToggleBuilder.build();
      }

      return this.setEditOption(this.plugin.versionHandler.setOnyxNbtString(itemStack, "value", (String)currentValue), option);
   }

/**
    * Builds the option list shown in the item editor for one shop entry: material, name, lore,
    * prices, stock, NBT, commands and type-specific extras.
    */
   public List<ItemStack> getAllKeys(String shopSection, String pageId) {
      ShopItem shopItem = this.plugin.getShopItem(shopSection, pageId);
      Config config = ConfigManager.getShop(shopSection);
      String pagesPath = "pages." + pageId;
      ArrayList optionItems = new ArrayList();
      ItemBuilder itemBuilder = new ItemBuilder(XMaterial.GRASS_BLOCK.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_MATERIAL.get()));
      if (config.getString(pagesPath + ".material") != null && !config.getString(pagesPath + ".material").isEmpty()) {
         itemBuilder.setCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_MATERIAL.get()).builder().color('a').append(config.getString(pagesPath + ".material")).build()
            )
         );
      }

      optionItems.add(this.setEditOption(itemBuilder.build(), ItemEditor.Option.MATERIAL));
      ItemBuilder displayNameBuilder = new ItemBuilder(XMaterial.NAME_TAG.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_DISPLAYNAME.get()));
      if (config.getString(pagesPath + ".displayname") != null && !config.getString(pagesPath + ".displayname").isEmpty()) {
         displayNameBuilder.setCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_DISPLAYNAME.get())
                  .builder()
                  .append(SendMessage.fromConfig(config.getString(pagesPath + ".displayname")))
                  .build()
            )
         );
      }

      optionItems.add(this.setEditOption(displayNameBuilder.build(), ItemEditor.Option.DISPLAYNAME));
      ItemBuilder nameBuilder = new ItemBuilder(XMaterial.NAME_TAG.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_NAME.get()));
      if (config.getString(pagesPath + ".name") != null && !config.getString(pagesPath + ".name").isEmpty()) {
         nameBuilder.setCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_NAME.get())
                  .builder()
                  .append(SendMessage.fromConfig(config.getString(pagesPath + ".name")))
                  .build()
            )
         );
      }

      optionItems.add(this.setEditOption(nameBuilder.build(), ItemEditor.Option.NAME));
      ItemBuilder buyPriceBuilder = new ItemBuilder(XMaterial.GOLD_NUGGET.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_BUY_PRICE.get()));
      if (config.getString(pagesPath + ".buy") != null && !config.getString(pagesPath + ".buy").isEmpty()) {
         buyPriceBuilder.setCLore(
            Arrays.asList(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_BUY_PRICE.get()).builder().append(config.getString(pagesPath + ".buy")).build())
         );
      }

      optionItems.add(this.setEditOption(buyPriceBuilder.build(), ItemEditor.Option.BUY_PRICE));
      ItemBuilder sellPriceBuilder = new ItemBuilder(XMaterial.GOLD_NUGGET.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SELL_PRICE.get()));
      if (config.getString(pagesPath + ".sell") != null && !config.getString(pagesPath + ".sell").isEmpty()) {
         sellPriceBuilder.setCLore(
            Arrays.asList(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_SELL_PRICE.get()).builder().append(config.getString(pagesPath + ".sell")).build())
         );
      }

      optionItems.add(this.setEditOption(sellPriceBuilder.build(), ItemEditor.Option.SELL_PRICE));
      ItemBuilder loreBuilder = new ItemBuilder(XMaterial.MOJANG_BANNER_PATTERN.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_LORE.get()))
         .hideFlags();
      if (!config.getStringList(pagesPath + ".lore").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_LORE.get()));
         config.getStringList(pagesPath + ".lore").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("- " + loreLine)));
         loreBuilder.setCLore(loreLines);
      }

      optionItems.add(this.setEditOption(loreBuilder.build(), ItemEditor.Option.LORE));
      ItemBuilder displayLoreBuilder = new ItemBuilder(XMaterial.MOJANG_BANNER_PATTERN.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_DISPLAYLORE.get()))
         .hideFlags();
      if (!config.getStringList(pagesPath + ".displaylore").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_DISPLAYLORE.get()));
         config.getStringList(pagesPath + ".displaylore").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("- " + loreLine)));
         displayLoreBuilder.setCLore(loreLines);
      }

      optionItems.add(this.setEditOption(displayLoreBuilder.build(), ItemEditor.Option.DISPLAYLORE));
      ItemBuilder slotBuilder = new ItemBuilder(XMaterial.TRIPWIRE_HOOK.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SLOT.get()));
      if (config.getString(pagesPath + ".slot") != null && !config.getString(pagesPath + ".slot").isEmpty()) {
         slotBuilder.setCLore(
            Arrays.asList(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_SLOT.get()).builder().append(config.getString(pagesPath + ".slot")).build())
         );
      }

      optionItems.add(this.setEditOption(slotBuilder.build(), ItemEditor.Option.SLOT));
      ItemBuilder stackSizeBuilder = new ItemBuilder(XMaterial.FEATHER.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_STACK_SIZE.get()));
      if (config.getString(pagesPath + ".stack-size") != null && !config.getString(pagesPath + ".stack-size").isEmpty()) {
         stackSizeBuilder.setCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_STACK_SIZE.get()).builder().append(config.getString(pagesPath + ".stack-size")).build()
            )
         );
         stackSizeBuilder.setAmount(config.getInt(pagesPath + ".stack-size", 16));
      }

      optionItems.add(this.setEditOption(stackSizeBuilder.build(), ItemEditor.Option.STACK_SIZE));
      ItemBuilder enchantmentsBuilder = new ItemBuilder(XMaterial.ENCHANTED_BOOK.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_ENCHANTMENT.get()));
      if (!config.getStringList(pagesPath + ".enchantments").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_ENCHANTMENT.get()));
         config.getStringList(pagesPath + ".enchantments").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("- " + loreLine)));
         enchantmentsBuilder.setCLore(loreLines);
      }

      optionItems.add(this.setEditOption(enchantmentsBuilder.build(), ItemEditor.Option.ENCHANTMENTS));
      boolean enchantmentGlint = config.getBoolean(pagesPath + ".enchantment-glint");
      ItemBuilder glintBuilder = new ItemBuilder(enchantmentGlint ? XMaterial.ENCHANTED_BOOK.parseItem() : XMaterial.BOOK.parseItem())
         .withDisplayName(Lang.TOGGLE_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_ENCHANTMENT_GLINT.get()))
         .withCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_ENCHANTMENT_GLINT.get())
                  .builder()
                  .append(enchantmentGlint ? ChatColor.GREEN + "true" : ChatColor.RED + "false")
                  .build()
            )
         );
      optionItems.add(
         this.setEditOption(this.plugin.versionHandler.setOnyxNbtString(glintBuilder.build(), "value", String.valueOf(enchantmentGlint)), ItemEditor.Option.ENCHANTMENT_GLINT)
      );
      if (this.isFirework(shopSection, pagesPath)) {
         ItemBuilder fireworkBuilder = new ItemBuilder(XMaterial.FIREWORK_ROCKET.parseItem())
            .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.FIREWORK_OPTIONS.get()));
         optionItems.add(this.setEditOption(fireworkBuilder.build(), ItemEditor.Option.FIREWORK));
      } else {
         ItemBuilder fireworkBuilder = new ItemBuilder(XMaterial.FIREWORK_ROCKET.parseItem());
         List multiple = Lang.DISABLED_FIREWORK_OPTIONS.getMultiple();
         fireworkBuilder.setCDisplayName((Translatable)multiple.get(0));
         fireworkBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(fireworkBuilder.build());
      }

      if (this.isPotion(shopSection, pagesPath)) {
         ItemBuilder potionBuilder = new ItemBuilder(XMaterial.POTION.parseItem())
            .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_POTIONTYPES.get()))
            .hideFlags();
         if (!config.getStringList(pagesPath + ".potiontypes").isEmpty()) {
            ArrayList loreLines = new ArrayList();
            loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_POTIONTYPES.get()));
            config.getStringList(pagesPath + ".potiontypes").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("- " + loreLine)));
            potionBuilder.setCLore(loreLines);
         }

         optionItems.add(this.setEditOption(this.plugin.versionHandler.setPotionType(potionBuilder.build(), PotionTypes.HEALING), ItemEditor.Option.POTIONTYPES));
      } else {
         ItemBuilder potionBuilder = new ItemBuilder(XMaterial.POTION.parseItem());
         List multiple = Lang.DISABLED_POTIONTYPES_OPTION.getMultiple();
         potionBuilder.setCDisplayName((Translatable)multiple.get(0));
         potionBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         potionBuilder.hideFlags();
         optionItems.add(potionBuilder.build());
      }

      if (this.isSpawner(shopSection, pagesPath)) {
         ItemBuilder spawnerBuilder = new ItemBuilder(XMaterial.BLAZE_SPAWN_EGG.parseItem());
         spawnerBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SPAWNER_TYPE.get()));
         if (config.getString(pagesPath + ".spawnertype") != null && !config.getString(pagesPath + ".spawnertype").isEmpty()) {
            spawnerBuilder.setCLore(
               Arrays.asList(
                  Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_SPAWNER_TYPE.get()).builder().append(config.getString(pagesPath + ".spawnertype")).build()
               )
            );
         }

         optionItems.add(this.setEditOption(spawnerBuilder.build(), ItemEditor.Option.SPAWNERTYPE));
      } else {
         ItemBuilder spawnerBuilder = new ItemBuilder(XMaterial.BLAZE_SPAWN_EGG.parseItem());
         List multiple = Lang.DISABLED_SPAWNER_TYPE_OPTION.getMultiple();
         spawnerBuilder.setCDisplayName((Translatable)multiple.get(0));
         spawnerBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(spawnerBuilder.build());
      }

      if (this.isKnowledgeBook(shopSection, pagesPath)) {
         ItemBuilder recipeBuilder = new ItemBuilder(XMaterial.KNOWLEDGE_BOOK.parseItem());
         recipeBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_RECIPE.get()));
         if (!config.getStringList(pagesPath + ".recipes").isEmpty()) {
            ArrayList loreLines = new ArrayList();
            loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_RECIPE.get()));
            config.getStringList(pagesPath + ".recipes").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("- " + loreLine)));
            recipeBuilder.setCLore(loreLines);
         }

         optionItems.add(this.setEditOption(recipeBuilder.build(), ItemEditor.Option.RECIPES));
      } else {
         ItemBuilder recipeBuilder = new ItemBuilder(XMaterial.KNOWLEDGE_BOOK.parseItem());
         List multiple = Lang.DISABLED_RECIPE_OPTION.getMultiple();
         recipeBuilder.setCDisplayName((Translatable)multiple.get(0));
         recipeBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(recipeBuilder.build());
      }

      if (this.isPlayerHead(shopSection, pagesPath)) {
         ItemBuilder skullOwnerBuilder = new ItemBuilder(XMaterial.PLAYER_HEAD.parseItem());
         skullOwnerBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SKULLOWNER.get()));
         if (config.getString(pagesPath + ".skullowner") != null && !config.getString(pagesPath + ".skullowner").isEmpty()) {
            skullOwnerBuilder.setCLore(
               Arrays.asList(
                  Lang.CURRENT_VALUE
                     .get()
                     .replace("%option%", Lang.OPTION_SKULLOWNER.get())
                     .builder()
                     .append(SendMessage.fromConfig(config.getString(pagesPath + ".skullowner")))
                     .build()
               )
            );
         }

         optionItems.add(this.setEditOption(skullOwnerBuilder.build(), ItemEditor.Option.SKULLOWNER));
      } else {
         ItemBuilder skullOwnerBuilder = new ItemBuilder(XMaterial.PLAYER_HEAD.parseItem());
         List multiple = Lang.DISABLED_SKULLOWNER_OPTION.getMultiple();
         skullOwnerBuilder.setCDisplayName((Translatable)multiple.get(0));
         skullOwnerBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(skullOwnerBuilder.build());
      }

      if (this.isLeatherArmor(shopSection, pagesPath)) {
         ItemBuilder armorColorBuilder = new ItemBuilder(XMaterial.LEATHER_CHESTPLATE.parseItem());
         armorColorBuilder.setArmorColor(Color.fromRGB(39680));
         armorColorBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_ARMORCOLOR.get()));
         if (config.getString(pagesPath + ".armorcolor") != null && !config.getString(pagesPath + ".armorcolor").isEmpty()) {
            armorColorBuilder.setCLore(
               Arrays.asList(
                  Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_ARMORCOLOR.get()).builder().append(config.getString(pagesPath + ".armorcolor")).build()
               )
            );
         }

         if (this.plugin.version >= 117) {
            armorColorBuilder.hideFlags();
         }

         optionItems.add(this.setEditOption(armorColorBuilder.build(), ItemEditor.Option.ARMORCOLOR));
      } else {
         ItemBuilder armorColorBuilder = new ItemBuilder(XMaterial.LEATHER_CHESTPLATE.parseItem());
         armorColorBuilder.setArmorColor(Color.RED);
         List multiple = Lang.DISABLED_ARMORCOLOR_OPTION.getMultiple();
         armorColorBuilder.setCDisplayName((Translatable)multiple.get(0));
         armorColorBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         if (this.plugin.version >= 117) {
            armorColorBuilder.hideFlags();
         }

         optionItems.add(armorColorBuilder.build());
      }

      ItemBuilder nbtDataBuilder = new ItemBuilder(XMaterial.WRITABLE_BOOK.parseItem());
      nbtDataBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_NBTDATA.get()));
      if (config.getString(pagesPath + ".NBTData") != null && !config.getString(pagesPath + ".NBTData").isEmpty()) {
         nbtDataBuilder.setCLore(
            Arrays.asList(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_NBTDATA.get()).builder().append(config.getString(pagesPath + ".NBTData")).build())
         );
      }

      optionItems.add(this.setEditOption(nbtDataBuilder.build(), ItemEditor.Option.NBTDATA));
      ItemBuilder buyCommandsBuilder = new ItemBuilder(XMaterial.CHAIN_COMMAND_BLOCK.parseItem());
      buyCommandsBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_BUY_COMMANDS.get()));
      if (!config.getStringList(pagesPath + ".buy-commands").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_BUY_COMMANDS.get()));
         config.getStringList(pagesPath + ".buy-commands").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("&f- " + loreLine)));
         buyCommandsBuilder.setCLore(loreLines);
      }

      optionItems.add(this.setEditOption(buyCommandsBuilder.build(), ItemEditor.Option.BUY_COMMANDS));
      ItemBuilder sellCommandsBuilder = new ItemBuilder(XMaterial.CHAIN_COMMAND_BLOCK.parseItem());
      sellCommandsBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SELL_COMMANDS.get()));
      if (!config.getStringList(pagesPath + ".sell-commands").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_SELL_COMMANDS.get()));
         config.getStringList(pagesPath + ".sell-commands").forEach(loreLine -> loreLines.add(SendMessage.fromConfig("&f- " + loreLine)));
         sellCommandsBuilder.setCLore(loreLines);
      }

      optionItems.add(this.setEditOption(sellCommandsBuilder.build(), ItemEditor.Option.SELL_COMMANDS));
      ItemBuilder globalStockBuilder = new ItemBuilder(XMaterial.ENDER_CHEST.parseItem());
      if (config.contains(pagesPath + ".stock-limit-player")) {
         List<Translatable> multiple = Lang.DISABLED_OPTION_CONFLICT.getMultiple();
         multiple.forEach(loreLine -> loreLine.replace("%option%", Lang.GLOBAL_STOCK_OPTIONS.get()).replace("%option2%", Lang.OPTION_PLAYER_STOCK.get()));
         globalStockBuilder.setCDisplayName((Translatable)multiple.get(0));
         globalStockBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(globalStockBuilder.build());
      } else {
         globalStockBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.GLOBAL_STOCK_OPTIONS.get()));
         optionItems.add(this.setEditOption(globalStockBuilder.build(), ItemEditor.Option.GLOBAL_STOCK));
      }

      ItemBuilder playerStockBuilder = new ItemBuilder(XMaterial.CHEST.parseItem());
      if (config.contains(pagesPath + ".stock-limit-global")) {
         List<Translatable> multiple = Lang.DISABLED_OPTION_CONFLICT.getMultiple();
         multiple.forEach(loreLine -> loreLine.replace("%option%", Lang.PLAYER_STOCK_OPTIONS.get()).replace("%option2%", Lang.OPTION_GLOBAL_STOCK.get()));
         playerStockBuilder.setCDisplayName((Translatable)multiple.get(0));
         playerStockBuilder.setCLore(multiple.size() > 0 ? multiple.subList(1, multiple.size()) : multiple);
         optionItems.add(playerStockBuilder.build());
      } else {
         playerStockBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.PLAYER_STOCK_OPTIONS.get()));
         optionItems.add(this.setEditOption(playerStockBuilder.build(), ItemEditor.Option.PLAYER_STOCK));
      }

      if (this.plugin.dynamicPricing) {
         ItemBuilder dynamicPricingBuilder = new ItemBuilder(shopItem.isDynamicPricing() ? XMaterial.COMPARATOR.parseItem() : XMaterial.REPEATER.parseItem());
         dynamicPricingBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.DYNAMIC_PRICING_OPTIONS.get()));
         if (shopItem.isDynamicPricing()) {
            dynamicPricingBuilder.withEnchantGlint();
         }

         optionItems.add(this.setEditOption(dynamicPricingBuilder.build(), ItemEditor.Option.DYNAMIC_PRICING));
      } else {
         ItemBuilder dynamicPricingBuilder = new ItemBuilder(shopItem.isDynamicPricing() ? XMaterial.COMPARATOR.parseItem() : XMaterial.REPEATER.parseItem());
         dynamicPricingBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.DYNAMIC_PRICING_OPTIONS.get()));
         dynamicPricingBuilder.setCLore(Lang.DISABLED_DYNAMIC_PRICING_OPTION.getMultiple());
         optionItems.add(dynamicPricingBuilder.build());
      }

      ItemBuilder subSectionBuilder = new ItemBuilder(shopItem.isLinked() ? XMaterial.ENDER_EYE.parseItem() : XMaterial.ENDER_PEARL.parseItem());
      subSectionBuilder.setCDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_SUBSECTION.get()));
      if (shopItem.isLinked()) {
         subSectionBuilder.setCLore(
            Arrays.asList(
               Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_SUBSECTION.get()).builder().append(ChatColor.WHITE + shopItem.getSubSection()).build()
            )
         );
      }

      optionItems.add(this.setEditOption(subSectionBuilder.build(), ItemEditor.Option.SUB_SECTION));
      return optionItems;
   }

   private ItemStack setEditOption(ItemStack itemStack, ItemEditor.Option option) {
      return this.plugin.versionHandler.setEditOption(itemStack, option.getKey());
   }

   public List<ItemStack> getAvailableActions(String shopSection, String pageId, String optionKey) {
      ArrayList actionItems = new ArrayList();
      ItemBuilder itemBuilder = new ItemBuilder(XMaterial.BARRIER.parseItem());
      itemBuilder.setDisplayName(Lang.DISABLED_ACTION.get());
      ItemBuilder addBuilder = new ItemBuilder(XMaterial.EMERALD_BLOCK.parseItem());
      addBuilder.setDisplayName(Lang.ADD_ACTION.get().replace("%key%", optionKey));
      ItemBuilder editBuilder = new ItemBuilder(XMaterial.NAME_TAG.parseItem());
      editBuilder.setDisplayName(Lang.EDIT_ACTION.get().replace("%key%", optionKey));
      ItemBuilder removeBuilder = new ItemBuilder(XMaterial.REDSTONE_BLOCK.parseItem());
      removeBuilder.setDisplayName(Lang.REMOVE_ACTION.get().replace("%key%", optionKey));
      optionKey = optionKey.equals("global stock")
         ? "stock-limit-global"
         : (
            optionKey.equals("player stock")
               ? "stock-limit-player"
               : (optionKey.equals("global stock timer") ? "auto-restock-global" : (optionKey.equals("player stock timer") ? "auto-restock-player" : optionKey))
         );
      if (ConfigManager.getShop(shopSection).get("pages." + pageId + "." + optionKey) == null) {
         actionItems.add(0, this.plugin.versionHandler.setAction(addBuilder.build(), "ADD"));
         actionItems.add(1, itemBuilder.build());
         actionItems.add(2, itemBuilder.build());
      } else if (this.allListKeys.contains(optionKey)) {
         actionItems.add(0, this.plugin.versionHandler.setAction(addBuilder.build(), "ADD"));
         if (ConfigManager.getShop(shopSection).getConfigurationSection("pages." + pageId).getStringList(optionKey).isEmpty()) {
            actionItems.add(1, itemBuilder.build());
            actionItems.add(2, itemBuilder.build());
         } else {
            actionItems.add(1, this.plugin.versionHandler.setAction(editBuilder.build(), "EDIT"));
            actionItems.add(2, this.plugin.versionHandler.setAction(removeBuilder.build(), "REMOVE"));
         }
      } else {
         actionItems.add(0, itemBuilder.build());
         actionItems.add(1, this.plugin.versionHandler.setAction(editBuilder.build(), "EDIT"));
         if (optionKey.equalsIgnoreCase("material")) {
            actionItems.add(2, itemBuilder.build());
         } else {
            actionItems.add(2, this.plugin.versionHandler.setAction(removeBuilder.build(), "REMOVE"));
         }
      }

      return actionItems;
   }

   public List<String> getMultipleItemLore(String... loreLines) {
      ArrayList expandedLore = new ArrayList();

      for (String loreLine : loreLines) {
         if (loreLine.contains("\n")) {
            expandedLore.addAll(Arrays.asList(loreLine.split("\n")));
         } else {
            expandedLore.add(loreLine);
         }
      }

      return expandedLore;
   }

   private Material getMaterial(String shopSection, String itemPath) {
      String configuredMaterial = ConfigManager.getShop(shopSection).getString(itemPath + ".material");
      if (configuredMaterial == null || configuredMaterial.isEmpty()) {
         return null;
      } else if (!configuredMaterial.contains(":")) {
         Optional optional = XMaterial.matchXMaterial(configuredMaterial);
         if (!optional.isPresent()) {
            return null;
         } else {
            ItemStack itemStack = ((XMaterial)optional.get()).parseItem();
            return itemStack == null ? null : itemStack.getType();
         }
      } else {
         try {
            return OnyxShop.getInstance().getItemManager().getSPM(null, configuredMaterial).getType();
         } catch (ItemLoadException exception) {
            SendMessage.warnMessage("Could not get material value of item: '" + configuredMaterial + "'");
            return null;
         }
      }
   }

   private boolean isFirework(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      return material == null ? false : material.equals(XMaterial.FIREWORK_ROCKET.parseMaterial());
   }

   private boolean isLeatherArmor(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      if (material == null) {
         return false;
      } else {
         ItemStack itemStack = new ItemStack(material);
         return itemStack.getItemMeta() instanceof LeatherArmorMeta;
      }
   }

   private boolean isPlayerHead(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      return material == null ? false : XMaterial.matchXMaterial(material).equals(XMaterial.PLAYER_HEAD);
   }

   private boolean isKnowledgeBook(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      return material == null ? false : XMaterial.matchXMaterial(material).equals(XMaterial.KNOWLEDGE_BOOK);
   }

   private boolean isSpawner(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      return material == null ? false : XMaterial.matchXMaterial(material).equals(XMaterial.SPAWNER);
   }

   private boolean isPotion(String shopSection, String itemPath) {
      Material material = this.getMaterial(shopSection, itemPath);
      return material == null ? false : PotionTypes.canHaveEffects(material);
   }

   public ItemStack getPotion(String potionName, String shopSection, String itemPath) {
      ItemBuilder itemBuilder = new ItemBuilder(Material.BARRIER);
      itemBuilder.setDisplayName(potionName);
      Material material = this.getMaterial(shopSection, itemPath);
      if (material == null) {
         return itemBuilder.build();
      } else {
         Optional optional = PotionTypes.matchPotionType(potionName);
         if (optional.isPresent() && ((PotionTypes)optional.get()).isSupported()) {
            boolean isSplashPotion = XMaterial.matchXMaterial(ConfigManager.getShop(shopSection).getString(itemPath + ".material")).get() == XMaterial.SPLASH_POTION;
            return ((PotionTypes)optional.get()).addEffect(new ItemStack(material), isSplashPotion);
         } else {
            return itemBuilder.build();
         }
      }
   }

   public ItemStack getBook(String itemId) {
      try {
         return this.plugin.enchantsProvider.getEnchant(itemId).getBook();
      } catch (ItemLoadException exception) {
         ItemBuilder itemBuilder = new ItemBuilder(Material.BARRIER);
         itemBuilder.setDisplayName(itemId);
         return itemBuilder.build();
      }
   }

   public SimpleEnchantment getChosenEnchantment(String shopSection, String itemPath, Integer enchantIndex) {
      List enchantsOfItem = this.plugin.enchantsProvider.getEnchantsOfItem(this.plugin.getShopItem(shopSection, itemPath).getItemToGive());
      if (enchantsOfItem.size() == 1) {
         enchantIndex = 0;
      }

      return enchantIndex >= 0 && enchantIndex < enchantsOfItem.size() ? (SimpleEnchantment)enchantsOfItem.get(enchantIndex) : null;
   }

   public PotionEffect getChosenPotionEffectType(String shopSection, String pageId, int potionIndex) {
      if (ConfigManager.getShop(shopSection).getStringList("pages." + pageId + ".potiontypes").size() == 1) {
         potionIndex = 0;
      }

      if (potionIndex >= 0 && potionIndex < ConfigManager.getShop(shopSection).getStringList("pages." + pageId + ".potiontypes").size()) {
         Optional optional = PotionTypes.matchPotionType((String)ConfigManager.getShop(shopSection).getStringList("pages." + pageId + ".potiontypes").get(potionIndex));
         if (optional.isPresent() && ((PotionTypes)optional.get()).isSupported()) {
            return ((PotionTypes)optional.get()).parsePotionEffect();
         }
      }

      return null;
   }

   public void loadItemChanges(ItemEditor.Action action, ItemEditor.Option option, String itemId) {
      optionReload:
      switch (action) {
         case EDIT:
         case ADD:
         case REMOVE:
            if (option == ItemEditor.Option.SLOT) {
               this.plugin.addSection(itemId.split("\\.")[0], new ShopCategory(this.plugin, itemId.split("\\.")[0]));
            } else {
               this.plugin.getSection(itemId.split("\\.")[0]).reloadItem(itemId);
               switch (option) {
                  case BUY_PRICE:
                  case SELL_PRICE:
                     if (this.plugin.getShopItem(itemId).isDynamicPricing()) {
                        SendMessage.logDebugMessage("Detected price change for item '" + itemId + "', reloading DynamicPricing...");
                     }
                  case DYNAMIC_PRICING_ENABLE:
                  case DYNAMIC_PRICING_MAX_STOCK:
                     if (this.plugin.getShopItem(itemId).isDynamicPricing()) {
                        this.plugin.getDynamicPricingProvider().reload();
                     }
                     break optionReload;
                  case PLAYER_STOCK_LIMIT:
                  case PLAYER_STOCK_TIMER:
                  case PLAYER_STOCK_FREQUENCY:
                  case GLOBAL_STOCK_LIMIT:
                  case GLOBAL_STOCK_TIMER:
                  case GLOBAL_STOCK_FREQUENCY:
                     this.plugin.getLimitedStockProvider().reload();
               }
            }
            break;
         case ADD_ITEM:
            this.plugin.getSection(itemId.split("\\.")[0]).addNewItem(itemId);
            break;
         case REMOVE_ITEM:
            this.plugin.addSection(itemId.split("\\.")[0], new ShopCategory(this.plugin, itemId.split("\\.")[0]));
      }

      if (!this.plugin.shopItemsByMaterialName.isEmpty()) {
         this.plugin.shopItemsByMaterialName.clear();
      }

      this.plugin.startupReload.getShopItemsByMaterialName();
   }

   private String getNextAvailablePosition(String shopSection) {
      Config config = ConfigManager.getShop(shopSection);
      ConfigurationSection pages = config.getConfigurationSection("pages");
      if (pages == null || pages.getKeys(false).isEmpty()) {
         return "page1.items.1";
      }

      LinkedList sectionIds = new LinkedList(pages.getKeys(false));
      String lastPage = (String)sectionIds.get(sectionIds.size() - 1);
      int contentSlots = CalculateAmount.getPageContentSlots(
         config.getInt("pages." + lastPage + ".gui-rows", 6), this.plugin.navBar.isEnabled(shopSection)
      );
      ConfigurationSection pageItems = config.getConfigurationSection("pages." + lastPage + ".items");
      if (pageItems == null) {
         return lastPage + ".items.1";
      }

      if (pageItems.getKeys(false).size() >= contentSlots) {
         return "page" + Methods.getNextPageNumber(pages) + ".items.1";
      }

      Set keys = pageItems.getKeys(false);
      int nextSlot = keys.size() + 1;

      while (keys.contains(String.valueOf(nextSlot))) {
         nextSlot++;
      }

      return lastPage + ".items." + nextSlot;
   }

   public void openItemEditorCreateItem(Player player, ShopItem shopItem, String materialName, Double buyPrice, Double sellPrice) {
      if (materialName == null) {
         new ChooseValue(player, shopItem, ItemEditor.Option.MATERIAL, ItemEditor.Action.ADD, -1, 1);
      } else if (buyPrice == null) {
         new AnvilGUI.Builder()
            .onComplete((viewer, input) -> {
               try {
                  Double parsedPrice = ItemEditorInput.parsePrice(input);
                  if (parsedPrice == null) {
                     return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                  }

                  this.plugin.runTaskLaterFor(() -> this.openItemEditorCreateItem(player, shopItem, materialName, parsedPrice, null), player, 1L);
                  return AnvilGUI.Response.close();
               } catch (NumberFormatException exception) {
                  return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
               }
            })
            .onClose(viewer -> this.plugin.runTaskLaterFor(() -> this.openItemEditorCreateItem(viewer, shopItem, null, null, null), viewer, 1L))
            .text(Lang.OPTION_BUY_PRICE.get().getLegacy())
            .itemLeft(new ItemStack(Material.PAPER))
            .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", Lang.OPTION_BUY_PRICE.get()).getLegacy())
            .plugin(this.plugin)
            .open(player);
      } else if (sellPrice == null) {
         new AnvilGUI.Builder()
            .onComplete((viewer, input) -> {
               try {
                  Double parsedPrice = ItemEditorInput.parsePrice(input);
                  if (parsedPrice == null) {
                     return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                  }

                  this.plugin.runTaskLaterFor(() -> this.openItemEditorCreateItem(player, shopItem, materialName, buyPrice, parsedPrice), player, 1L);
                  return AnvilGUI.Response.close();
               } catch (NumberFormatException exception) {
                  return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
               }
            })
            .onClose(viewer -> this.plugin.runTaskLaterFor(() -> this.openItemEditorCreateItem(viewer, shopItem, materialName, null, null), viewer, 1L))
            .text(Lang.OPTION_SELL_PRICE.get().getLegacy())
            .itemLeft(new ItemStack(Material.PAPER))
            .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", Lang.OPTION_SELL_PRICE.get()).getLegacy())
            .plugin(this.plugin)
            .open(player);
      } else {
         String nextAvailablePosition = this.getNextAvailablePosition(shopItem.section);
         ConfigManager.getShop(shopItem.section).set("pages." + nextAvailablePosition + ".material", materialName);
         ConfigManager.getShop(shopItem.section).set("pages." + nextAvailablePosition + ".buy", buyPrice);
         ConfigManager.getShop(shopItem.section).set("pages." + nextAvailablePosition + ".sell", sellPrice);
         ConfigManager.saveShop(shopItem.section);
         new ConclusionScreen(player, shopItem, null, ItemEditor.Action.ADD_ITEM, shopItem.section + "." + nextAvailablePosition);
      }
   }

   public void openAvailableResultsForOption(Player player, ItemEditor.Option option, ItemEditor.Action action, ShopItem shopItem, int index) {
      boolean changed = false;
      switch (option) {
         case MATERIAL:
            new ChooseValue(player, shopItem, option, action, index, 1);
            return;
         case BUY_PRICE:
         case SELL_PRICE:
         case SLOT:
         case STACK_SIZE:
         case DYNAMIC_PRICING_MAX_STOCK:
            if (action != ItemEditor.Action.REMOVE) {
               new AnvilGUI.Builder()
                  .onComplete((viewer, input) -> {
                     try {
                        Object newValue;
                        if (option != ItemEditor.Option.BUY_PRICE && option != ItemEditor.Option.SELL_PRICE) {
                           int max = option == ItemEditor.Option.SLOT
                              ? this.plugin.maxShopSize * 45
                              : (option == ItemEditor.Option.STACK_SIZE ? 64 : Integer.MAX_VALUE);
                           newValue = ItemEditorInput.parseInt(input, 1, max);
                        } else {
                           newValue = ItemEditorInput.parsePrice(input);
                        }

                        if (newValue == null) {
                           return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                        }

                        ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), newValue);
                        ConfigManager.saveShop(shopItem.section);
                        this.plugin.runTaskLaterFor(() -> new ConclusionScreen(player, shopItem, option, action, null), player, 1L);
                        return AnvilGUI.Response.close();
                     } catch (NumberFormatException exception) {
                        return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                     }
                  })
                  .onClose(viewer -> this.plugin.runTaskLaterFor(() -> new AvailableActions(player, shopItem, option), player, 1L))
                  .text(
                     action != ItemEditor.Action.ADD
                        ? (
                           option == ItemEditor.Option.BUY_PRICE
                              ? String.valueOf(shopItem.getBuyPrice())
                              : (
                                 option == ItemEditor.Option.SELL_PRICE
                                    ? String.valueOf(shopItem.getSellPrice())
                                    : (
                                       option == ItemEditor.Option.SLOT
                                          ? String.valueOf(this.plugin.getSection(shopItem.section).getItemLocs().indexOf(shopItem.itemLoc))
                                          : (option == ItemEditor.Option.STACK_SIZE ? String.valueOf(shopItem.getStackSize()) : option.getName())
                                    )
                              )
                        )
                        : option.getName()
                  )
                  .itemLeft(new ItemStack(Material.PAPER))
                  .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", option.getName()).getLegacy())
                  .plugin(this.plugin)
                  .open(player);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case NAME:
         case DISPLAYNAME:
         case NBTDATA:
         case PLAYER_STOCK_FREQUENCY:
         case GLOBAL_STOCK_FREQUENCY:
            if (action != ItemEditor.Action.REMOVE) {
               player.closeInventory();
               this.convFactory.startConversation(player, option, action, shopItem.getItemPath(), index);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case LORE:
         case DISPLAYLORE:
         case BUY_COMMANDS:
         case SELL_COMMANDS:
            if (action == ItemEditor.Action.ADD) {
               player.closeInventory();
               this.convFactory.startConversation(player, option, action, shopItem.getItemPath(), index);
               return;
            }

            if (action == ItemEditor.Action.EDIT) {
               if (ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey()).size() == 1) {
                  player.closeInventory();
                  this.convFactory.startConversation(player, option, action, shopItem.getItemPath(), index);
               } else if (index == -1) {
                  new IndexChooser(player, shopItem, option, action);
               } else {
                  player.closeInventory();
                  this.convFactory.startConversation(player, option, action, shopItem.getItemPath(), index);
               }

               return;
            }

            if (action == ItemEditor.Action.REMOVE) {
               if (ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey()).size() == 1) {
                  ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
                  changed = true;
               } else {
                  if (index == -1) {
                     new IndexChooser(player, shopItem, option, action);
                     return;
                  }

                  List optionValues = ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey());
                  optionValues.remove(index);
                  ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), optionValues);
                  changed = true;
               }
            }
         case HIDE_PRICING_LORE:
         case ENCHANTMENT_GLINT:
         case FIREWORK:
         case FIREWORK_DURATION:
         case FIREWORK_FLICKER:
         case FIREWORK_TRAIL:
         case FIREWORK_SHAPE:
         case COMPONENTS:
         case PLAYER_STOCK:
         case GLOBAL_STOCK:
         case LEVEL_REQUIREMENT:
         case SKULL_TEXTURE:
         case DYNAMIC_PRICING:
         case DYNAMIC_PRICING_ENABLE:
         default:
            break;
         case ENCHANTMENTS:
         case POTIONTYPES:
         case RECIPES:
         case FIREWORK_COLORS:
         case FIREWORK_FADE_COLORS:
         case SUB_SECTION:
            if (action == ItemEditor.Action.ADD) {
               new ChooseValue(player, shopItem, option, action, index, 1);
               return;
            }

            if (action == ItemEditor.Action.EDIT) {
               if (ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey()).size() == 1) {
                  new ChooseValue(player, shopItem, option, action, index, 1);
               } else if (index == -1) {
                  new IndexChooser(player, shopItem, option, action);
               } else {
                  new ChooseValue(player, shopItem, option, action, index, 1);
               }

               return;
            }

            if (action == ItemEditor.Action.REMOVE) {
               if (ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey()).size() == 1) {
                  ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
                  changed = true;
               } else {
                  if (index == -1) {
                     new IndexChooser(player, shopItem, option, action);
                     return;
                  }

                  List optionValues = ConfigManager.getShop(shopItem.section).getStringList("pages." + shopItem.itemLoc + "." + option.getKey());
                  optionValues.remove(index);
                  ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), optionValues);
                  changed = true;
               }
            }
            break;
         case SPAWNERTYPE:
            if (action != ItemEditor.Action.REMOVE) {
               new ChooseValue(player, shopItem, option, action, index, 1);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case SKULLOWNER:
            if (action != ItemEditor.Action.REMOVE) {
               new AnvilGUI.Builder()
                  .onComplete((viewer, input) -> {
                     ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), input);
                     ConfigManager.saveShop(shopItem.section);
                     this.plugin.runTaskLaterFor(() -> new ConclusionScreen(player, shopItem, option, action, null), player, 1L);
                     return AnvilGUI.Response.close();
                  })
                  .onClose(viewer -> this.plugin.runTaskLaterFor(() -> new AvailableActions(player, shopItem, option), player, 1L))
                  .text(option.getName())
                  .itemLeft(new ItemStack(Material.PAPER))
                  .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", option.getName()).getLegacy())
                  .plugin(this.plugin)
                  .open(player);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case ARMORCOLOR:
            if (action != ItemEditor.Action.REMOVE) {
               new AnvilGUI.Builder()
                  .onComplete((viewer, input) -> {
                     input = input.replace("#", "");
                     if (input.startsWith("0x")) {
                        input = input.substring(2);
                     }

                     if (input.length() == 6) {
                        ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), input);
                        ConfigManager.saveShop(shopItem.section);
                        this.plugin.runTaskLaterFor(() -> new ConclusionScreen(player, shopItem, option, action, null), player, 1L);
                        return AnvilGUI.Response.close();
                     } else {
                        return AnvilGUI.Response.text("0x00FF00");
                     }
                  })
                  .onClose(viewer -> this.plugin.runTaskLaterFor(() -> new AvailableActions(player, shopItem, option), player, 1L))
                  .text("0x00FF00")
                  .itemLeft(new ItemStack(Material.PAPER))
                  .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", option.getName()).getLegacy())
                  .plugin(this.plugin)
                  .open(player);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case PLAYER_STOCK_LIMIT:
         case GLOBAL_STOCK_LIMIT:
            if (action != ItemEditor.Action.REMOVE) {
               new AnvilGUI.Builder()
                  .onComplete((viewer, input) -> {
                     try {
                        Integer newValue = ItemEditorInput.parseInt(input, -1, Integer.MAX_VALUE);
                        if (newValue == null) {
                           return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                        }

                        ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), newValue);
                        ConfigManager.saveShop(shopItem.section);
                        this.plugin.runTaskLaterFor(() -> new ConclusionScreen(player, shopItem, option, action, null), player, 1L);
                        return AnvilGUI.Response.close();
                     } catch (NumberFormatException exception) {
                        return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                     }
                  })
                  .onClose(viewer -> this.plugin.runTaskLaterFor(() -> new AvailableActions(player, shopItem, option), player, 1L))
                  .text(option.getName())
                  .itemLeft(new ItemStack(Material.PAPER))
                  .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", option.getName()).getLegacy())
                  .plugin(this.plugin)
                  .open(player);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
            break;
         case PLAYER_STOCK_TIMER:
         case GLOBAL_STOCK_TIMER:
            if (action != ItemEditor.Action.REMOVE) {
               new AnvilGUI.Builder()
                  .onComplete((viewer, input) -> {
                     try {
                        TimeUtils.getTime(input);
                        ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), input);
                        ConfigManager.saveShop(shopItem.section);
                        this.plugin.runTaskLaterFor(() -> new ConclusionScreen(player, shopItem, option, action, null), player, 1L);
                        return AnvilGUI.Response.close();
                     } catch (ParseException exception) {
                        return AnvilGUI.Response.text(Lang.NO_VALID_AMOUNT.get().getLegacy());
                     }
                  })
                  .onClose(viewer -> this.plugin.runTaskLaterFor(() -> new AvailableActions(player, shopItem, option), player, 1L))
                  .text("5d 12h 30m 10s")
                  .itemLeft(new ItemStack(Material.PAPER))
                  .title(Lang.ANVILGUI_ENTER_VALUE.get().replace("%option%", option.getName()).getLegacy())
                  .plugin(this.plugin)
                  .open(player);
               return;
            }

            ConfigManager.getShop(shopItem.section).set("pages." + shopItem.itemLoc + "." + option.getKey(), null);
            changed = true;
      }

      if (changed) {
         ConfigManager.saveShop(shopItem.section);
         new ConclusionScreen(player, shopItem, option, action, null);
      }
   }

   /**
    * Actions offered by the editor action menu.
    */
   public static enum Action {
      EDIT,
      ADD,
      REMOVE,
      ADD_ITEM,
      REMOVE_ITEM;

      private Action() {
      }
   }

   /**
    * Editable shop-item options, each tied to its configuration key and display name.
    */
   public static enum Option {
      MATERIAL("material", Lang.OPTION_MATERIAL.get()),
      BUY_PRICE("buy", Lang.OPTION_BUY_PRICE.get()),
      SELL_PRICE("sell", Lang.OPTION_SELL_PRICE.get()),
      NAME("name", Lang.OPTION_NAME.get()),
      DISPLAYNAME("displayname", Lang.OPTION_DISPLAYNAME.get()),
      LORE("lore", Lang.OPTION_LORE.get()),
      DISPLAYLORE("displaylore", Lang.OPTION_DISPLAYLORE.get()),
      HIDE_PRICING_LORE("hidePricingLore", Lang.OPTION_PRICING_LORE.get()),
      SLOT("slot", Lang.OPTION_SLOT.get()),
      STACK_SIZE("stack-size", Lang.OPTION_STACK_SIZE.get()),
      ENCHANTMENT_GLINT("enchantment-glint", Lang.OPTION_ENCHANTMENT_GLINT.get()),
      ENCHANTMENTS("enchantments", Lang.OPTION_ENCHANTMENT.get()),
      POTIONTYPES("potiontypes", Lang.OPTION_POTIONTYPES.get()),
      SPAWNERTYPE("spawnertype", Lang.OPTION_SPAWNER_TYPE.get()),
      RECIPES("recipes", Lang.OPTION_RECIPE.get()),
      SKULLOWNER("skullowner", Lang.OPTION_SKULLOWNER.get()),
      ARMORCOLOR("armorcolor", Lang.OPTION_ARMORCOLOR.get()),
      FIREWORK("firework", null),
      FIREWORK_DURATION("duration", Lang.OPTION_FIREWORK_DURATION.get()),
      FIREWORK_COLORS("colors", Lang.OPTION_FIREWORK_COLORS.get()),
      FIREWORK_FADE_COLORS("fade-colors", Lang.OPTION_FIREWORK_FADE_COLORS.get()),
      FIREWORK_FLICKER("flicker", Lang.OPTION_FIREWORK_FLICKER.get()),
      FIREWORK_TRAIL("trail", Lang.OPTION_FIREWORK_TRAIL.get()),
      FIREWORK_SHAPE("shape", Lang.OPTION_FIREWORK_SHAPE.get()),
      SUB_SECTION("section", Lang.OPTION_SUBSECTION.get()),
      NBTDATA("NBTData", Lang.OPTION_NBTDATA.get()),
      COMPONENTS("components", null),
      BUY_COMMANDS("buy-commands", Lang.OPTION_BUY_COMMANDS.get()),
      SELL_COMMANDS("sell-commands", Lang.OPTION_SELL_COMMANDS.get()),
      PLAYER_STOCK("player-stock", null),
      PLAYER_STOCK_LIMIT("stock-limit-player", Lang.OPTION_PLAYER_STOCK_LIMIT.get()),
      PLAYER_STOCK_TIMER("auto-restock-player", Lang.OPTION_PLAYER_STOCK_RESTOCK_TIME.get()),
      PLAYER_STOCK_FREQUENCY("auto-restock-player-frequency", Lang.OPTION_PLAYER_STOCK_RESTOCK_FREQUENCY.get()),
      GLOBAL_STOCK("global-stock", null),
      GLOBAL_STOCK_LIMIT("stock-limit-global", Lang.OPTION_GLOBAL_STOCK_LIMIT.get()),
      GLOBAL_STOCK_TIMER("auto-restock-global", Lang.OPTION_GLOBAL_STOCK_RESTOCK_TIME.get()),
      GLOBAL_STOCK_FREQUENCY("auto-restock-global-frequency", Lang.OPTION_GLOBAL_STOCK_RESTOCK_FREQUENCY.get()),
      LEVEL_REQUIREMENT("level-requirement", Lang.OPTION_LEVEL_REQUIREMENT.get()),
      SKULL_TEXTURE("skull-texture", Lang.OPTION_SKULL_TEXTURE.get()),
      DYNAMIC_PRICING("dynamic-pricing", Lang.OPTION_DYNAMIC_PRICING.get()),
      DYNAMIC_PRICING_ENABLE("dynamic-pricing.enabled", Lang.OPTION_DYNAMIC_PRICING_ENABLE.get()),
      DYNAMIC_PRICING_MAX_STOCK("dynamic-pricing.max-stock", Lang.OPTION_DYNAMIC_PRICING_MAX_STOCK.get());

      private final String key;
      private final String name;

      private Option(String key, Translatable displayName) {
         this.key = key;
         this.name = displayName != null ? displayName.getLegacy() : null;
      }

      public static ItemEditor.Option getFromKey(String key) {
         for (ItemEditor.Option option : values()) {
            if (option.getKey().equals(key)) {
               return option;
            }
         }

         return null;
      }

      public String getKey() {
         return this.key;
      }

      public String getName() {
         return this.name;
      }
   }
}
