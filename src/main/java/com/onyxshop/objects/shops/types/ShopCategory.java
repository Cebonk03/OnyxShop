package com.onyxshop.objects.shops.types;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ActionItem;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.LoreFormatter;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopPage;
import com.onyxshop.objects.ShopPageItems;
import com.onyxshop.objects.User;
import com.onyxshop.objects.mappings.ClickAction;
import com.onyxshop.objects.mappings.ClickMappings;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.objects.shops.ShopType;
import com.onyxshop.objects.titles.ShopTitle;
import com.onyxshop.providers.UserManager;
import com.onyxshop.util.InventoryUtil;
import com.onyxshop.util.ItemLayout;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.util.layouts.PageLayout;
import com.onyxshop.util.layouts.ReservedLayout;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Shop section organized as pages of items and optional sub-sections, with the usual
 * navigation, pricing, and requirement handling.
 */
public class ShopCategory implements ShopSection {
   private final String section;
   private final ShopTitle title;
   private final boolean subSection;
   private final boolean hidden;
   private final boolean dynamicLore;
   private final boolean navBar;
   private final long updateInterval;
   private boolean staticTitle;
   private ItemStack fillItem;
   private final List<String> pages;
   private final Map<Integer, ShopTitle> pageTitles = new HashMap<>();
   private final Map<Integer, ShopPageItems> shopPages = new HashMap<>();
   private final Map<String, DisplayItem> displayItems = new LinkedHashMap<>();
   private final List<String> clickCommands;
   private final ClickMappings mappings;
   private boolean closeMenu = false;
   public final OnyxShop plugin;
   private final boolean nms = OnyxShop.getInstance().versionHandler != null
      && ConfigManager.getConfig().getBoolean("use-nms", true)
      && Bukkit.getPluginManager().getPlugin("EcoEnchants") == null;
   public final List<String> itemLocs = new ArrayList<>();

   public ShopCategory(OnyxShop plugin, String shopId) {
      this.plugin = plugin;
      this.section = shopId;
      this.title = new ShopTitle(this.plugin.getSectionTitle(shopId), this.plugin.getBedrockSectionTitle(shopId));
      this.subSection = ConfigManager.getSection(this.section).getBoolean("sub-section");
      this.hidden = ConfigManager.getSection(this.section).getBoolean("hidden");
      this.dynamicLore = plugin.dynamicPricing;
      this.pages = this.plugin.getConfigManager().getPages(this.section, false);
      this.navBar = this.plugin.navBar.isEnabled(this.section);
      this.updateInterval = this.loadUpdateInterval();
      this.itemLocs.addAll(this.plugin.getConfigManager().getItemsRaw(this.section));
      this.mappings = ConfigManager.getSection(this.section).contains("click-mappings") ? new ClickMappings(shopId) : plugin.getClickMappings();
      if (!(this.clickCommands = ConfigManager.getSection(this.section).getStringList("click-commands")).isEmpty()) {
         this.closeMenu = ConfigManager.getSection(this.section).getBoolean("close-menu");
      } else {
         this.loadShopItems();
         this.staticTitle = this.isStaticTitle();
      }
   }

   @Override
   public Collection<DisplayItem> getDisplayItems() {
      return this.displayItems.values();
   }

   @Override
   public DisplayItem getDisplayItem(String itemId) {
      return this.displayItems.get(itemId);
   }

   @Override
   public boolean isActionItem(String itemId, String subKey) {
      return this.displayItems.get(itemId + "." + subKey) instanceof ActionItem;
   }

   @Override
   public Collection<ShopItem> getShopItems() {
      return this.displayItems
         .values()
         .stream()
         .filter(element -> ShopItem.class.equals(element.getClass()))
         .map(ShopItem.class::cast)
         .collect(Collectors.toCollection(ArrayList::new));
   }

   @Override
   public ShopItem getShopItem(String shopId) {
      DisplayItem displayItem = this.displayItems.get(shopId);
      return displayItem instanceof ShopItem ? (ShopItem)displayItem : null;
   }

   @Override
   public String getSection() {
      return this.section;
   }

   @Override
   public ShopPageItems getShopPageItems(int page) {
      return this.shopPages.get(page);
   }

   @Override
   public int getPages() {
      return this.pages.size();
   }

   @Override
   public long getUpdateInterval() {
      return this.updateInterval;
   }

   @Override
   public boolean isSubSection() {
      return this.subSection;
   }

   @Override
   public boolean isHidden() {
      return this.hidden;
   }

   @Override
   public boolean isCommandItem() {
      return !this.clickCommands.isEmpty();
   }

   @Override
   public List<String> getClickCommands() {
      return this.clickCommands;
   }

   @Override
   public boolean isCloseMenu() {
      return this.closeMenu;
   }

   @Override
   public List<String> getItemLocs() {
      return this.itemLocs;
   }

   @Override
   public List<String> getShopItemLocs() {
      return this.displayItems.values().stream().filter(element -> ShopItem.class.equals(element.getClass())).map(DisplayItem::itemLoc).collect(Collectors.toList());
   }

   @Override
   public ShopType getType() {
      return ShopType.CATEGORY;
   }

   @Override
   public ClickAction getClickAction(ClickType clickType) {
      return this.mappings.getAction(clickType);
   }

   @Override
   public int getPageForShopItem(String shopId) {
      return this.pages.indexOf(shopId.split("\\.")[0]) + 1;
   }

   @Override
   public List<ShopItem> getPageItems(int page) {
      return this.shopPages
         .get(page)
         .getItemOrder()
         .stream()
         .filter(Objects::nonNull)
         .map(element -> this.displayItems.get(this.section + "." + element))
         .filter(element -> element instanceof ShopItem)
         .map(element -> (ShopItem)element)
         .collect(Collectors.toList());
   }

   private void loadShopItems() {
      try {
         for (String shopId : this.itemLocs) {
            this.displayItems
               .put(
                  this.section + "." + shopId,
                  (DisplayItem)(ConfigManager.getShop(this.section).contains("pages." + shopId + ".action")
                     ? new ActionItem(this.plugin, this, shopId)
                     : new ShopItem(this.plugin, this, shopId))
               );
         }

         if (!this.pages.isEmpty()) {
            this.loadPages();
         } else {
            SendMessage.errorMessage("No pages found for shop " + this.section + ", adding empty page...");
            this.shopPages.put(1, new ShopPageItems(this.section));
            this.pageTitles.put(1, this.title);
         }
      } catch (NullPointerException exception) {
         exception.printStackTrace();
      }

      if (ConfigManager.getSection(this.section).get("fill-item") != null) {
         this.loadFillItem();
      }
   }

   private void loadFillItem() {
      try {
         this.fillItem = this.plugin.createItem.loadSectionItem(this.section, "fill-item");
      } catch (ItemLoadException exception) {
         SendMessage.errorMessage(Lang.EXCEPTION_LOADING_FILL_ITEM.get().replace("%section%", this.section));
         SendMessage.warnMessage(exception.getMessage());
      }
   }

   private void loadPages() {
      try {
         int pageNumber = 1;

         for (String pageId : this.pages) {
            Integer pageSize = this.getPageSize(pageId);
            int slotCount = this.plugin.navBar.isEnabled(this.section) ? (pageSize == null ? 45 : pageSize) : (pageSize == null ? 54 : pageSize);
            ItemLayout itemLayout = this.getItemLayout(pageId, slotCount);
            List loadedItemIds = this.plugin
               .calculateAmount
               .loadItemsInOrder((ItemLayout)(itemLayout == null ? new PageLayout(this.section) : itemLayout), this.section, pageId, pageSize, slotCount);
            if (pageSize == null) {
               pageSize = loadedItemIds.size() <= 45 && !loadedItemIds.isEmpty() ? CalculateAmount.getSlots(loadedItemIds.size()) : 54;
            }

            ArrayList itemOrder = new ArrayList();
            LinkedHashMap map = new LinkedHashMap();

            for (int size = 0; size < loadedItemIds.size(); size++) {
               String itemLoc = (String)loadedItemIds.get(size);
               if (itemLoc != null) {
                  map.put(size, this.displayItems.get(this.section + "." + itemLoc).getShopItem());
               }

               itemOrder.add(itemLoc);
            }

            this.shopPages.put(pageNumber, new ShopPageItems(map, itemOrder, this.section, pageSize));
            this.pageTitles.put(pageNumber, this.getPageTitle(pageId));
            pageNumber++;
         }
      } catch (Exception exception) {
         SendMessage.warnMessage("Error occurred while loading shop items for section " + this.section);
         exception.printStackTrace();
      }
   }

   private ItemLayout getItemLayout(String itemId, int slotCount) {
      List stringList = ConfigManager.getSection(this.section).getStringList("item-layout");
      if (stringList.isEmpty()) {
         return null;
      } else if (stringList.size() < slotCount / 9) {
         SendMessage.errorMessage(
            "Invalid item layout for " + this.section + " page '" + itemId + "': Expected " + slotCount / 9 + " rows of values, but got " + stringList.size() + " instead"
         );
         return null;
      } else {
         try {
            ArrayList reserved = new ArrayList();

            for (int index = 0; index < slotCount / 9; index++) {
               String[] rowCells = ((String)stringList.get(index)).split(" ");
               if (rowCells.length != 9) {
                  SendMessage.errorMessage(
                     "Invalid item layout for " + this.section + " page '" + itemId + "': Row " + (index + 1) + " contains less or more symbols, expected 9"
                  );
                  return null;
               }

               if (Arrays.stream(rowCells).anyMatch(element -> !element.equals("0") && !element.equals("1"))) {
                  SendMessage.errorMessage(
                     "Invalid item layout for "
                        + this.section
                        + " page '"
                        + itemId
                        + "': Items from row "
                        + (index + 1)
                        + " does not match expected values, expected 0 or 1"
                  );
                  return null;
               }

               Arrays.stream(rowCells).forEach(entry -> reserved.add(entry.equals("1")));
            }

            ReservedLayout reservedLayout = new ReservedLayout(this.section);

            for (int index = 0; index < slotCount / 9; index++) {
               for (int column = 0; column < 9; column++) {
                  int slotIndex = index * 9 + column;
                  if ((Boolean)reserved.get(slotIndex)) {
                     reservedLayout.reserve(slotIndex);
                  }
               }
            }

            return reservedLayout;
         } catch (IndexOutOfBoundsException exception) {
            SendMessage.errorMessage("Unexpected error occurred while loading item layout for " + this.section + " page '" + itemId + "'");
            exception.printStackTrace();
            return null;
         }
      }
   }

   private long loadUpdateInterval() {
      String intervalSetting = ConfigManager.getSection(this.section).getString("update-interval");
      if (intervalSetting == null) {
         return 0L;
      } else {
         try {
            return TimeUtils.getTime(intervalSetting) / 1000L * 20L;
         } catch (ParseException exception) {
            SendMessage.warnMessage("Invalid update-interval for shop '" + this.section + "', disabling periodic item updates...");
            return 0L;
         }
      }
   }

   private Integer getPageSize(String pageId) {
      if (!ConfigManager.getShop(this.section).contains("pages." + pageId + ".gui-rows")) {
         return null;
      } else {
         try {
            int page = Integer.parseInt(ConfigManager.getShop(this.section).getString("pages." + pageId + ".gui-rows"));
            if (page >= 1 && page <= 6) {
               return CalculateAmount.getScreenSlots(page, this.plugin.navBar.isEnabled(this.section));
            }

            SendMessage.warnMessage("Inventory size for page '" + pageId + "' from shop '" + this.section + "' has to be in range from 1-6, using default...");
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage("Invalid inventory size for page '" + pageId + "' from shop '" + this.section + "', using default...");
         }

         return null;
      }
   }

   private ShopTitle getPageTitle(String title) {
      Translatable bedrockTitle = null;
      if (ConfigManager.getShop(this.section).contains("pages." + title + ".bedrock-title")) {
         bedrockTitle = SendMessage.fromConfig(this.plugin.getInvTitle(ConfigManager.getShop(this.section).getString("pages." + title + ".bedrock-title")));
      }

      if (ConfigManager.getShop(this.section).contains("pages." + title + ".title")) {
         String chestTitle = ConfigManager.getShop(this.section).getString("pages." + title + ".title");
         return new ShopTitle(SendMessage.fromConfig(this.plugin.getInvTitle(chestTitle)), bedrockTitle);
      } else {
         return bedrockTitle != null ? new ShopTitle(this.title.getTitle(), bedrockTitle) : this.title;
      }
   }

   private boolean isStaticTitle() {
      String raw = this.title.getRaw();

      for (ShopTitle shopTitle : this.pageTitles.values()) {
         if (!shopTitle.getRaw().equals(raw) || !shopTitle.isStatic()) {
            return false;
         }
      }

      return true;
   }

   @Override
   public void openShopSection(Player player, boolean backButtonDisabled) {
      this.openShopSection(player, 1, backButtonDisabled);
   }

   @Override
   public void openShopSection(Player player, boolean backButtonDisabled, String shopId) {
      this.openShopSection(player, 1, backButtonDisabled, shopId);
   }

   @Override
   public void openShopSection(Player player, int page, boolean backButtonDisabled) {
      this.openShopSection(player, page, backButtonDisabled, null);
   }

   @Override
   public void openShopSection(Player player, int page, boolean backButtonDisabled, @Nullable String shopId) {
      ShopPageItems shopPageItems = this.shopPages.get(page);
      Map items = shopPageItems.getItems();
      User user = UserManager.getUser(player);
      boolean permission = PermissionsCache.hasPermission(player, "OnyxShop.itemindexes");
      boolean editorPermission = PermissionsCache.hasPermission(player, "OnyxShop.editshop.editor");
      boolean discountsActive = this.plugin.discountsActive && this.plugin.hasDiscount(this.section);
      boolean multipliersActive = this.plugin.multipliers && this.plugin.hasMultiplier(this.section);
      this.updateLore(
         items, player, user.isPr(), user.isBedrock(), discountsActive, multipliersActive, this.plugin.itemStockLore, this.plugin.sellLimits, editorPermission, permission, this.plugin.seasonalLore, page
      );
      if (this.plugin.bedrock && this.plugin.bedrockMenus && user.isBedrock() && this.plugin.getBedrockInventorys().isEnabledFor(player)) {
         this.plugin
            .getBedrockInventorys()
            .openShopSection(
               player,
               this,
               page,
               backButtonDisabled,
               shopId,
               items,
               shopPageItems.getItemOrder(),
               this.fillItem,
               this.pageTitles.get(page).getTitle(player, page, this.pages.size()),
               shopPageItems.getSize(),
               this.navBar
            );
      } else {
         int size = this.plugin.resizeGUI && user.isBedrock() ? 54 : shopPageItems.getSize();
         InventoryHolder holder = InventoryUtil.getTopHolder(player);
         if (holder instanceof ShopPage) {
            ShopPage shopPage = (ShopPage)holder;
            if (this.section.equals(shopPage.getSection()) && size == shopPage.getSize()) {
               shopPage.updateContents(this.plugin, player, items, shopPageItems.getItemOrder(), this.fillItem, page, this.navBar);
               if (!this.staticTitle) {
                  this.plugin.versionHandler.updateInventoryTitle(player, this.pageTitles.get(page).getTitle(player, page, this.pages.size()));
               }

               return;
            }
         }

         user.setOpenNewGUI(true);
         player.openInventory(
            new ShopPage(
                  this.plugin,
                  items,
                  shopPageItems.getItemOrder(),
                  this.fillItem,
                  player,
                  this.pageTitles.get(page).getTitle(player, page, this.pages.size()),
                  this.section,
                  page,
                  this.pages.size(),
                  backButtonDisabled,
                  this.navBar,
                  size,
                  shopId
               )
               .getInventory()
         );
      }
   }

   private void updateLore(
      Map<Integer, ItemStack> map,
      Player player,
      boolean isPr,
      boolean isBedrock,
      boolean discountsActive,
      boolean multipliersActive,
      boolean itemStockLore,
      boolean sellLimits,
      boolean editorPermission,
      boolean itemIndexesPermission,
      boolean seasonalLore,
      int page
   ) {
      LoreFormatter.PageIndex pageIndex = new LoreFormatter.PageIndex(this.section, page);
      map.replaceAll((key, itemStack) -> {
         if (itemStack.getType().equals(Material.AIR)) {
            return (ItemStack)itemStack;
         } else {
            DisplayItem displayItem = this.displayItems.get(this.section + "." + this.shopPages.get(page).getItemOrder().get(key));
            if (displayItem instanceof ShopItem) {
               return this.updateLore(pageIndex, (ShopItem)displayItem, itemStack, player, isPr, isBedrock, discountsActive, multipliersActive, itemStockLore, sellLimits, editorPermission, itemIndexesPermission, seasonalLore, page);
            } else if (!(displayItem instanceof ActionItem)) {
               return (ItemStack)itemStack;
            } else {
               return this.updateLore((ActionItem)displayItem, itemStack, player, isPr || isBedrock, false, itemIndexesPermission, page);
            }
         }
      });
   }

   private ItemStack updateLore(
      LoreFormatter.PageIndex pageIndex,
      ShopItem shopItem,
      ItemStack itemStack,
      Player player,
      boolean isPr,
      boolean isBedrock,
      boolean discountsActive,
      boolean multipliersActive,
      boolean itemStockLore,
      boolean sellLimits,
      boolean editorPermission,
      boolean itemIndexesPermission,
      boolean seasonalLore,
      int page
   ) {
      if (shopItem.isHideIfUnmet() && shopItem.getRequirements().stream().anyMatch(element -> !element.isMet(player))) {
         return shopItem.getIfUnmet() != null ? shopItem.getIfUnmet().getItem(player) : this.fillItem;
      } else {
         try {
            return this.plugin
               .getLoreFormatter()
               .format(
                  pageIndex,
                  shopItem,
                  itemStack,
                  player,
                  this.section,
                  this.nms && !shopItem.rgb,
                  isPr,
                  isBedrock,
                  discountsActive,
                  multipliersActive,
                  itemStockLore,
                  sellLimits,
                  editorPermission,
                  itemIndexesPermission,
                  shopItem.hasPermission(player, "shop", true),
                  this.dynamicLore,
                  seasonalLore && shopItem.hasSeasonModifier(player.getWorld().getName()),
                  page,
                  this.getPages()
               );
         } catch (Exception exception) {
            SendMessage.logDebugMessage("Error occurred while updating shop lore of shop item '" + shopItem.getItemPath() + "'");
            exception.printStackTrace();
            return itemStack;
         }
      }
   }

   private ItemStack updateLore(ActionItem actionItem, ItemStack itemStack, Player player, boolean forcePlainLore, boolean showItemEditorLore, boolean editorPermission, int page) {
      if (actionItem.isHideIfUnmet() && actionItem.getRequirements().stream().anyMatch(element -> !element.isMet(player))) {
         return actionItem.getIfUnmet() != null ? actionItem.getIfUnmet().getItem(player) : this.fillItem;
      } else {
         try {
            return this.plugin
               .getLoreFormatter()
               .format(
                  actionItem,
                  itemStack,
                  player,
                  this.plugin.getEcoHandler().getEcon(this.section).getType(),
                  this.section,
                  this.nms,
                  forcePlainLore,
                  showItemEditorLore,
                  editorPermission,
                  page,
                  this.getPages()
               );
         } catch (Exception exception) {
            SendMessage.logDebugMessage("Error occurred while updating shop lore of action item '" + actionItem.getItemPath() + "'");
            exception.printStackTrace();
            return itemStack;
         }
      }
   }

   @Override
   public ItemStack updateItem(Player player, ShopItem shopItem) {
      ItemStack itemStack = new ItemStack(shopItem.getShopItem());
      boolean permission = PermissionsCache.hasPermission(player, "OnyxShop.itemindexes");
      boolean editorPermission = PermissionsCache.hasPermission(player, "OnyxShop.editshop.editor");
      boolean discountsActive = this.plugin.discountsActive && this.plugin.hasDiscount(this.section);
      boolean multipliersActive = this.plugin.multipliers && this.plugin.hasMultiplier(this.section);
      return this.updateLore(
         (LoreFormatter.PageIndex)null,
         shopItem,
         itemStack,
         player,
         UserManager.getUser(player).isPr(),
         UserManager.getUser(player).isBedrock(),
         discountsActive,
         multipliersActive,
         this.plugin.itemStockLore,
         this.plugin.sellLimits,
         editorPermission,
         permission,
         this.plugin.seasonalLore,
         this.getPageForShopItem(shopItem.itemLoc())
      );
   }

   @Override
   public void reloadItem(String itemId) {
      ShopItem shopItem = new ShopItem(this.plugin, this, itemId.split("\\.", 2)[1]);
      this.displayItems.put(itemId, shopItem);
      this.shopPages.get(this.getPageForShopItem(shopItem.itemLoc)).setItem(shopItem.itemLoc, shopItem.getShopItem());
   }

   @Override
   public void addNewItem(String itemId) {
      ShopItem shopItem = new ShopItem(this.plugin, this, itemId.split("\\.", 2)[1]);
      this.displayItems.put(itemId, shopItem);
      this.itemLocs.add(shopItem.itemLoc);
      ShopPageItems shopPageItems = this.shopPages.get(this.shopPages.size());
      if (shopPageItems.getItemOrder().contains(null)) {
         // The page still has a free content slot; addItem() picks the first one. This also
         // avoids reading the last occupied index of a page that has no items yet.
         shopPageItems.addItem(shopItem.itemLoc);
         shopPageItems.setItem(shopItem.itemLoc, shopItem.getShopItem());
      } else {
         // A full page's replacement page is created in the shop config by the editor command;
         // it becomes visible after the shop reload that the command asks the user to run.
      }

      if (this.plugin.dynamicPricing) {
         this.plugin.getDynamicPricingProvider().reload();
      }
   }
}
