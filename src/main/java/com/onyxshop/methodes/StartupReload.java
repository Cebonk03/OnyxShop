package com.onyxshop.methodes;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.VersionHandler;
import com.onyxshop.api.events.ShopItemsLoadEvent;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.objects.LoreFormatter;
import com.onyxshop.objects.SectionItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopSearch;
import com.onyxshop.objects.TransactionMenus;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.objects.shops.types.ShopCategory;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.RotatingShopProvider;
import com.onyxshop.providers.StandProvider;
import com.onyxshop.util.AnvilGUI;
import com.onyxshop.util.BackButton;
import com.onyxshop.util.ItemProviderType;
import com.onyxshop.util.ItemType;
import com.onyxshop.util.LocalizedItemStack;
import com.onyxshop.util.NBTMaps;
import com.onyxshop.util.ServerInfo;
import com.onyxshop.util.SortOrder;
import com.onyxshop.util.exceptions.ShopLoadException;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.inventory.ItemStack;

/**
 * Startup and {@code /sreload} orchestration: reloads titles, items, pricing/store providers and
 * menus in the order the plugin expects, and resolves the version-specific {@link VersionHandler}
 * reflectively. Runs on the server thread during enable/reload; not safe to call concurrently.
 */
public class StartupReload {
   private OnyxShop plugin;

   public StartupReload(OnyxShop plugin) {
      this.plugin = plugin;
   }

/**
    * Resolves and caches every shop section's inventory title (and its Bedrock variant).
    */
   public void loadInventoryTitles() {
      this.plugin.getSectionTitles().clear();
      this.plugin.getBedrockSectionTitles().clear();
      HashMap sectionTitles = new HashMap();
      HashMap bedrockSectionTitles = new HashMap();

      for (String shopId : this.plugin.getShopSections()) {
         String title = ConfigManager.getShop(shopId).getString("title");
         if (title == null || title.isEmpty()) {
            title = ConfigManager.getShop(shopId).getString("item.name");
         }

         if (title != null && !title.isEmpty()) {
            sectionTitles.put(shopId, SendMessage.fromConfig(this.plugin.getInvTitle(title)));
         } else {
            sectionTitles.put(shopId, Lang.DISPLAYNAME_NULL.get());
         }

         String bedrockTitle = ConfigManager.getShop(shopId).getString("bedrock-title");
         if (bedrockTitle != null && !bedrockTitle.isEmpty()) {
            bedrockSectionTitles.put(shopId, SendMessage.fromConfig(this.plugin.getInvTitle(bedrockTitle)));
         }
      }

      this.plugin.setSectionTitles(sectionTitles);
      this.plugin.setBedrockSectionTitles(bedrockSectionTitles);
      this.plugin.getTitleManager().load();
   }

/**
    * Copies any bundled language file that is missing from the data folder.
    */
   public void checkIfLanguageFilesExist() {
      String[] languageFiles = new String[]{
         "lang-cs.yml",
         "lang-de.yml",
         "lang-en.yml",
         "lang-es.yml",
         "lang-fr.yml",
         "lang-hu.yml",
         "lang-it.yml",
         "lang-ja.yml",
         "lang-ko.yml",
         "lang-nl.yml",
         "lang-pl.yml",
         "lang-pt.yml",
         "lang-ro.yml",
         "lang-ru.yml",
         "lang-sk.yml",
         "lang-sv.yml",
         "lang-tr.yml",
         "lang-uk.yml",
         "lang-vi.yml",
         "lang-zh_cn.yml",
         "lang-zh_hk.yml",
         "lang-zh_tw.yml"
      };

      for (String fileName : languageFiles) {
         if (!new File(this.plugin.getDataFolder() + File.separator + "lang", fileName).exists()) {
            this.plugin.saveResource("lang" + File.separator + fileName, false);
         }
      }
   }

   /**
    * Reloads every shop item and menu resource from disk.
    *
    * @param skipVersionCheck true on a plugin reload, where the startup version check already ran
    */
   public void loadItems(boolean skipVersionCheck) {
      this.plugin.allowEnchanted = ConfigManager.getConfig().getBoolean("items.enchanted-variants", true);
      if (this.usesEnchantmentVariations()) {
         this.plugin.getEnchantCostManager().reload();
      }

      SendMessage.infoMessage(Lang.LOADING_ITEMS.get());
      if (!this.plugin.shopItemsByMaterialName.isEmpty()) {
         this.plugin.shopItemsByMaterialName.clear();
      }

      if (ConfigManager.getModules().getBoolean("shop-stands.enabled")) {
         if (this.plugin.getStandProvider() == null) {
            this.plugin.setStandProvider(new StandProvider(this.plugin));
            this.plugin.shopStands = true;
         } else {
            this.plugin.getStandProvider().reload();
         }
      }

      this.plugin.createItem.reloadPrices();
      this.plugin.boughtItemsLore = ConfigManager.getConfig().getBoolean("items.show-bought-lore");
      this.plugin.allowUnsafeEnchants = ConfigManager.getConfig().getBoolean("items.allow-unsafe-enchants");
      this.plugin.shopSearch = ConfigManager.getGui().getBoolean("menus.search.enabled", true);
      this.plugin.discountsActive = ConfigManager.getModules().getBoolean("discounts.enabled");
      this.plugin.multipliers = ConfigManager.getModules().getBoolean("sell-multipliers.enabled");
      this.plugin.ignoredNBTData = ConfigManager.getConfig()
         .getStringList("items.ignored-nbt-tags")
         .stream()
         .map(element -> NBTMaps.getTag(element, null, "items.ignored-nbt-tags"))
         .collect(Collectors.toList());
      if (ConfigManager.getConfig().getBoolean("items.allow-renamed")) {
         this.plugin.ignoredNBTData.add(NBTMaps.DISPLAYNAME.getTag());
      }

      if (ConfigManager.getConfig().getBoolean("items.allow-lore")) {
         this.plugin.ignoredNBTData.add(NBTMaps.LORE.getTag());
      }

      this.plugin.dropItemsOnGround = ConfigManager.getConfig().getBoolean("transactions.drop-remaining-items");
      this.plugin.MMB = ConfigManager.getConfig().getBoolean("selling.shift-right-click-all", true);
      this.plugin.maxShopSize = ConfigManager.getConfig().getInt("items.max-shop-pages", 50);
      this.plugin.allowIllegalStacks = ConfigManager.getConfig().getBoolean("items.allow-illegal-stacks");
      this.plugin.useItemName = ConfigManager.getConfig().getBoolean("transactions.use-item-name", true);
      this.plugin.permissionLore = ConfigManager.getConfig().getBoolean("items.show-permission-lore", true);
      this.plugin.permissionRankName = ConfigManager.getConfig().getBoolean("items.show-permission-group-name", true);
      this.plugin.matchMeta = ConfigManager.getConfig().getBoolean("items.match-meta", true);
      this.plugin.navBar.loadNavBars();
      this.plugin.navBar.createCustomPlayerProfile();
      this.plugin.mainMenuSize = CalculateAmount.getScreenSlots(
         ConfigManager.getGui().getInt("menus.main.rows", 6), this.plugin.navBar.isEnableMainNav()
      );
      this.plugin.setMainMenuItemSlots(this.plugin.calculateAmount.getMainMenuItemSlots());
      this.plugin.itemStockLore = ConfigManager.getConfig().getBoolean("items.show-stock-lore");
      this.plugin.seasonalLore = ConfigManager.getModules().getBoolean("seasonal-pricing.lore-icons.enabled");
      this.plugin.getTransactionLog().saveUnsaved();
      this.plugin.bedrock = this.plugin.getServer().getPluginManager().getPlugin("floodgate") != null;
      this.plugin.resizeGUI = ConfigManager.getGui().getBoolean("bedrock.resize-menus", true);
      this.plugin.bedrockMenus = ConfigManager.getGui().getBoolean("bedrock.forms.enabled", false);
      this.plugin.perPlayerLanguages = ConfigManager.getConfig().getBoolean("language.per-player", true);
      this.plugin.bannedGamemodes = ConfigManager.getConfig().getStringList("transactions.banned-gamemodes").stream().filter(element -> {
         try {
            GameMode.valueOf(element);
            return true;
         } catch (IllegalArgumentException exception) {
            SendMessage.warnMessage("Failed to load banned gamemode like '" + element + "'");
            return false;
         }
      }).<GameMode>map(GameMode::valueOf).collect(Collectors.toList());
      this.plugin.createItem.isLatestVersion(skipVersionCheck);
      if (this.plugin.getServer().getPluginManager().isPluginEnabled("Vault")) {
         this.plugin.loadChat();
      }

      if (!ConfigManager.getConfig().getBoolean("players.use-vault-prefix-suffix", true)
         || this.plugin.getServer().getPluginManager().isPluginEnabled("Essentials")
            && this.plugin.getServer().getPluginManager().getPlugin("Essentials").getConfig().getBoolean("change-displayname")
            && this.plugin
               .getServer()
               .getPluginManager()
               .getPlugin("Essentials")
               .getConfig()
               .getBoolean("add-prefix-suffix", this.plugin.getServer().getPluginManager().isPluginEnabled("EssentialsChat"))) {
         this.plugin.prefixSuffix = false;
      }

      TransactionMenus.load(this.plugin);
      BackButton.init();
      this.plugin.sellShulkers = ConfigManager.getConfig().getBoolean("selling.shulker-boxes", true);
      this.plugin.setLoreFormatter(new LoreFormatter(this.plugin));
      String defaultSearchMode = ConfigManager.getGui().getString("menus.search.default-mode", "BY_NAME");

      try {
         this.plugin.defaultSearchMode = ShopSearch.QueryMethod.valueOf(defaultSearchMode);
      } catch (IllegalArgumentException exception) {
         SendMessage.warnMessage("Invalid default search mode for '" + defaultSearchMode + "'");
         this.plugin.defaultSearchMode = ShopSearch.QueryMethod.BY_NAME;
      }

      HashMap<String, SectionItem> map = new HashMap<>();
      Map<Integer, String> mainMenuItemSlots = this.plugin.getMainMenuItemSlots();

      for (Entry<Integer, String> entry : mainMenuItemSlots.entrySet()) {
         SectionItem sectionItem;
         if (!map.containsKey(entry.getValue())) {
            map.put((String)entry.getValue(), sectionItem = new SectionItem(this.plugin, (String)entry.getValue()));
         } else {
            sectionItem = (SectionItem)map.get(entry.getValue());
         }

         sectionItem.addSlot((Integer)entry.getKey());
      }

      this.plugin.setSectionItems(map);
      this.plugin.stopRotatingShops();
      HashSet invalidSections = new HashSet();

      for (String shopId : this.plugin.getShopSections()) {
         ShopType shopType = ShopType.valueOf(ConfigManager.getShop(shopId).getString("shop-type", "CATEGORY"));

         try {
            this.plugin
               .addSection(
                  shopId, (ShopSection)(shopType == ShopType.ROTATING ? new RotatingShopProvider(this.plugin, shopId) : new ShopCategory(this.plugin, shopId))
               );
         } catch (NullPointerException exception) {
            invalidSections.add(shopId);
            SendMessage.errorMessage("Failed to create section " + shopId + ": ");
            exception.printStackTrace();
         } catch (ShopLoadException exception) {
            invalidSections.add(shopId);
            SendMessage.errorMessage("Failed to create section " + shopId + ": " + exception.getMessage());
         }
      }

      this.plugin.getShopSections().removeAll(invalidSections);
      if (ConfigManager.getGui().getBoolean("menus.main.fill-item.enabled", true)) {
         LocalizedItemStack localizedItemStack = this.plugin.createItem.createFillItem(ConfigManager.getGui().getConfigurationSection("menus.main.fill-item"), null);
         if (localizedItemStack != null) {
            this.plugin.createItem.fillItem = localizedItemStack.getItem();
         } else {
            SendMessage.logDebugMessage(Lang.ITEMS_PATH_IN_CONFIG.get().replace("%location%", "menus.main.fill-item"));
         }
      } else {
         this.plugin.createItem.fillItem = null;
      }

      if (PlaceholderAPIHook.enabled) {
         this.plugin.getEcoHandler().translatePlaceholdersDelayed();
      }

      if (this.plugin.discountsActive) {
         this.setupDiscounts();
      }

      if (this.plugin.multipliers) {
         this.loadSellMultipliers();
      }

      this.plugin.getQueryBuilder().reload();
      this.getShopItemsByMaterialName();
      this.putShopItemsByOrder();
      Bukkit.getPluginManager().callEvent(new ShopItemsLoadEvent());
   }

   private double validatedPercentage(double percentage, String configLabel, double minValue, double maxValue, String optionName) {
      if (percentage > minValue && percentage <= maxValue) {
         return percentage;
      }

      if (percentage != 0.0) {
         SendMessage.warnMessage(
            "Ignoring out-of-range " + optionName + " value " + percentage + " for '" + configLabel + "' (expected " + minValue + " to " + maxValue + ")"
         );
      }

      return 0.0;
   }

   private void setupDiscounts() {
      HashMap<String, HashMap<String, Double>> discountsBySection = new HashMap<>();

      for (String sectionId : ConfigManager.getModules().getConfigurationSection("discounts.by-section").getKeys(false)) {
         if (sectionId.equals("*") || sectionId.equals("all")) {
            for (String shopId : this.plugin.getShopSections()) {
               HashMap<String, Double> sectionDiscounts = discountsBySection.getOrDefault(shopId, new HashMap<>());

               for (String discountKey : ConfigManager.getModules().getConfigurationSection("discounts.by-section." + sectionId).getKeys(false)) {
                  double discount = this.validatedPercentage(ConfigManager.getModules().getDouble("discounts.by-section." + sectionId + "." + discountKey), discountKey, 0.0, 100.0, "discount");
                  if (discount != 0.0) {
                     sectionDiscounts.put(discountKey, discount);
                  }
               }

               if (!sectionDiscounts.isEmpty()) {
                  discountsBySection.put(shopId, sectionDiscounts);
               }
            }
         } else if (this.plugin.getShopSections().contains(sectionId)) {
            HashMap<String, Double> sectionDiscounts = discountsBySection.getOrDefault(sectionId, new HashMap<>());

            for (String discountKey : ConfigManager.getModules().getConfigurationSection("discounts.by-section." + sectionId).getKeys(false)) {
               double discount = this.validatedPercentage(ConfigManager.getModules().getDouble("discounts.by-section." + sectionId + "." + discountKey), discountKey, 0.0, 100.0, "discount");
               if (discount != 0.0) {
                  sectionDiscounts.put(discountKey, discount);
               }
            }

            if (!sectionDiscounts.isEmpty()) {
               discountsBySection.put(sectionId, sectionDiscounts);
            }
         } else {
            SendMessage.warnMessage(Lang.CANNOT_FIND_DISCOUNTED_SECTION.get().replace("%section%", sectionId));
         }
      }

      if (!discountsBySection.isEmpty()) {
         this.plugin.setDiscounts(discountsBySection);
      }
   }

   private void loadSellMultipliers() {
      HashMap<String, HashMap<String, Double>> multipliersBySection = new HashMap<>();

      for (String sectionId : ConfigManager.getModules().getConfigurationSection("sell-multipliers.by-section").getKeys(false)) {
         if (sectionId.equals("*") || sectionId.equals("all")) {
            for (String shopId : this.plugin.getShopSections()) {
               HashMap<String, Double> sectionMultipliers = multipliersBySection.getOrDefault(shopId, new HashMap<>());

               for (String multiplierKey : ConfigManager.getModules().getConfigurationSection("sell-multipliers.by-section." + sectionId).getKeys(false)) {
                  double multiplier = this.validatedPercentage(ConfigManager.getModules().getDouble("sell-multipliers.by-section." + sectionId + "." + multiplierKey), multiplierKey, -100.0, 1000.0, "sell multiplier");
                  if (multiplier != 0.0) {
                     sectionMultipliers.put(multiplierKey, multiplier);
                  }
               }

               if (!sectionMultipliers.isEmpty()) {
                  multipliersBySection.put(shopId, sectionMultipliers);
               }
            }
         } else if (this.plugin.getShopSections().contains(sectionId)) {
            HashMap<String, Double> sectionMultipliers = multipliersBySection.getOrDefault(sectionId, new HashMap<>());

            for (String multiplierKey : ConfigManager.getModules().getConfigurationSection("sell-multipliers.by-section." + sectionId).getKeys(false)) {
               double multiplier = this.validatedPercentage(ConfigManager.getModules().getDouble("sell-multipliers.by-section." + sectionId + "." + multiplierKey), multiplierKey, -100.0, 1000.0, "sell multiplier");
               if (multiplier != 0.0) {
                  sectionMultipliers.put(multiplierKey, multiplier);
               }
            }

            if (!sectionMultipliers.isEmpty()) {
               multipliersBySection.put(sectionId, sectionMultipliers);
            }
         } else {
            SendMessage.warnMessage(
               "Cannot add sell multipliers for section '%section%', either the shop section is disabled or not found.".replace("%section%", sectionId)
            );
         }
      }

      if (!multipliersBySection.isEmpty()) {
         this.plugin.setSellMultipliers(multipliersBySection);
      }
   }

   private boolean usesEnchantmentVariations() {
      if (this.plugin.allowEnchanted) {
         return true;
      } else {
         for (String shopId : ConfigManager.getShops()) {
            if (ConfigManager.getShop(shopId).getBoolean("enchanted-variants")) {
               return true;
            }

            for (String itemLoc : this.plugin.getConfigManager().getItemsRaw(shopId)) {
               String itemSectionKey = (this.plugin.getShopType(shopId) == ShopType.CATEGORY ? "pages." : "") + itemLoc;
               if (ConfigManager.getShop(shopId).getBoolean(itemSectionKey + ".enchanted-variants")) {
                  return true;
               }
            }
         }

         return false;
      }
   }

/**
    * Rebuilds the material-name index of sellable shop items and registers custom item providers.
    */
   public void getShopItemsByMaterialName() {
      this.plugin.getItemManager().clearShopItemIds();

      for (String shopId : this.plugin.getShopSections()) {
         ShopSection section = this.plugin.getSection(shopId);
         if (section.getType() != ShopType.ROTATING) {
            for (ShopItem shopItem : section.getShopItems()) {
               if (!shopItem.hasItemError() && !shopItem.isDisplayItem()) {
                  ItemStack itemStack = shopItem.getItemToGive();
                  if (itemStack == null) {
                     continue;
                  }

                  String materialName = itemStack.getType().name();
                  List shopItemsForMaterial = this.plugin.shopItemsByMaterialName.getOrDefault(materialName, new ArrayList<>());
                  shopItemsForMaterial.add(shopItem);
                  this.plugin.shopItemsByMaterialName.put(materialName, shopItemsForMaterial);
                  String item = this.plugin.getItemManager().getItem(shopItem.getShopItem());
                  if (item != null) {
                     String[] names = item.split(":", 2);
                     ItemProviderType itemProviderType = ItemProviderType.fromPrefix(names[0]);
                     if (itemProviderType != null && itemProviderType != ItemProviderType.HEAD_DATABASE) {
                        this.plugin.getItemManager().registerItem(names[1], new ItemType(itemProviderType));
                     }
                  }
               }
            }
         }
      }
   }

/**
    * Sorts each material bucket according to the configured sell-order preference.
    */
   public void putShopItemsByOrder() {
      SortOrder sortOrder = SortOrder.fromConfig();
      if (sortOrder != SortOrder.SHOP_LOAD_ORDER) {
         for (String shopId : this.plugin.shopItemsByMaterialName.keySet()) {
            List<ShopItem> sortedItems = this.plugin.shopItemsByMaterialName.get(shopId);
            if (sortedItems.size() >= 2) {
               switch (sortOrder) {
                  case DESCENDING_SELL_PRICE:
                     sortedItems.sort((firstItem, secondItem) -> Double.compare(secondItem.getSellPrice(), firstItem.getSellPrice()));
                     break;
                  case ASCENDING_SELL_PRICE:
                     sortedItems.sort((firstItem, secondItem) -> Double.compare(firstItem.getSellPrice(), secondItem.getSellPrice()));
               }
            }
         }
      }
   }

/**
    * Re-runs the update check when an update checker is configured.
    */
   public void updateAvailable() {
      if (this.plugin.updateChecker != null) {
         this.plugin.updateChecker.checkForUpdates();
      }
   }

/**
    * Resolves the NMS version handler for the running server; disables the plugin on unsupported
    * versions.
    */
   public void setupPluginVersion() {
      ServerInfo.Version version = ServerInfo.getVersion();
      if (version == ServerInfo.Version.UNKOWN_VERSION) {
         SendMessage.errorMessage("===================================================");
         SendMessage.errorMessage(" ");
         SendMessage.errorMessage(Lang.COULD_NOT_FIND_VALID_VERSION.get());
         SendMessage.errorMessage("Version: " + Bukkit.getBukkitVersion());
         SendMessage.errorMessage(" ");
         SendMessage.errorMessage("===================================================");
         Bukkit.getPluginManager().disablePlugin(OnyxShop.getInstance());
      } else if (version.olderOrEqualAs(ServerInfo.Version.v1_16_R2)) {
         SendMessage.errorMessage("===================================================");
         SendMessage.errorMessage(" ");
         SendMessage.errorMessage(
            "This server version is not supported anymore on this plugin version, please downgrade to v5.30.1 or lower to keep using the plugin on this server version"
         );
         SendMessage.errorMessage("Version: " + Bukkit.getBukkitVersion());
         SendMessage.errorMessage(" ");
         SendMessage.errorMessage("===================================================");
         Bukkit.getPluginManager().disablePlugin(OnyxShop.getInstance());
      } else {
         try {
            String shopId = OnyxShop.class.getPackage().getName() + ".versions";
            this.plugin.versionHandler = (VersionHandler)Class.forName(
                  shopId
                     + "."
                     + (
                        ServerInfo.supportsPaper()
                              && (version == ServerInfo.Version.v1_21_R6 || version == ServerInfo.Version.v1_21_R7)
                              && ServerInfo.usesMojangMappings()
                           ? "paper_"
                           : ""
                     )
                     + version.name()
                     + "."
                     + version.name()
               )
               .newInstance();
            AnvilGUI.WRAPPER = (VersionHandler.AnvilGUI)Class.forName(
                  shopId
                     + "."
                     + (
                        ServerInfo.supportsPaper()
                              && (version == ServerInfo.Version.v1_21_R6 || version == ServerInfo.Version.v1_21_R7)
                              && ServerInfo.usesMojangMappings()
                           ? "paper_"
                           : ""
                     )
                     + version.name()
                     + ".GUIAnvil"
               )
               .newInstance();
            SendMessage.infoMessage(Lang.MINECRAFT_VERSION_USING.get().replace("%version%", Bukkit.getBukkitVersion().split("-")[0].split("\\.build")[0]));
         } catch (InstantiationException | IllegalAccessException | ClassCastException | ClassNotFoundException exception) {
            SendMessage.errorMessage("===================================================");
            SendMessage.errorMessage(" ");
            SendMessage.errorMessage("You are running a unsupported server version, please use a supported server version or update the plugin");
            SendMessage.errorMessage("Version: " + Bukkit.getBukkitVersion());
            SendMessage.errorMessage(" ");
            SendMessage.errorMessage("===================================================");
            exception.printStackTrace();
            Bukkit.getPluginManager().disablePlugin(OnyxShop.getInstance());
         }
      }
   }

/**
    * Logs a reminder when debug mode is enabled.
    */
   public void checkDebugMode() {
      if (ConfigManager.getConfig().getBoolean("debug.enabled", true)) {
         SendMessage.infoMessage(Lang.DEBUG_MODE_ENABLED.get());
      }
   }
}
