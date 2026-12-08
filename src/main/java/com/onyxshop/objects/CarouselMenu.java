package com.onyxshop.objects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.ShopSection;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.providers.UserManager;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
* The main shop menu as a carousel: one row of category icons with previous/next arrows,
* four rows showing the selected category's items, and a bottom row with product paging
* and close controls. Slot-to-section mapping is per instance because icons move.
*/
public class CarouselMenu extends ShopInventory implements ShopContentView {
   public static final int SIZE = 54;
   public static final int PREV_SLOT = 0;
   public static final int NEXT_SLOT = 8;
   public static final int PRODUCT_START = 9;
   public static final int PRODUCT_END = 44;
   public static final int PRODUCT_SLOTS = 36;
   public static final int PAGE_PREV_SLOT = 48;
   public static final int PAGE_INFO_SLOT = 49;
   public static final int PAGE_NEXT_SLOT = 50;
   public static final int CLOSE_SLOT = 53;

   private final OnyxShop plugin = OnyxShop.getInstance();
   private final Player player;
   private final Inventory inventory;
   private final List<String> sectionIds;
   private final Map<Integer, String> slotToSection = new HashMap<>();
   private final List<String> productIds = new ArrayList<>();
   private final Map<String, ItemStack> productStacks = new HashMap<>();
   private int selectedIndex;
   private int productPage = 1;

   public static void open(Player player) {
      OnyxShop plugin = OnyxShop.getInstance();
      if (plugin.bedrock && plugin.bedrockMenus && UserManager.getUser(player).isBedrock() && plugin.getBedrockInventorys().isEnabledFor(player)) {
         plugin.getBedrockInventorys().openMainMenu(player);
      } else {
         List<String> sectionIds = visibleSections(player);
         if (sectionIds.isEmpty()) {
            SendMessage.warnMessage("No visible shop sections configured for the carousel");
         } else {
            new CarouselMenu(player, sectionIds);
         }
      }
   }

   private static List<String> visibleSections(Player player) {
      OnyxShop plugin = OnyxShop.getInstance();
      List<String> sectionIds = new ArrayList<>();

      for (String sectionId : plugin.getShopSections()) {
         ShopSection section = plugin.getSection(sectionId);
         SectionItem sectionItem = plugin.getSectionItem(sectionId);
         if (section == null || sectionItem == null || section.isHidden() || section.isCommandItem()) {
            continue;
         }

         if (sectionItem.isHideIfNoPerms() && !PermissionsCache.hasPermission(player, "OnyxShop.shop." + sectionId.toLowerCase())) {
            continue;
         }

         sectionIds.add(sectionId);
      }

      Collections.sort(sectionIds);
      return sectionIds;
   }

   private CarouselMenu(Player player, List<String> sectionIds) {
      this.player = player;
      this.sectionIds = sectionIds;
      this.inventory = this.plugin.getMetaUtils().createInventory(this, SIZE, TitleManager.get(TitleManager.Menu.MAIN_MENU, player));
      this.selectedIndex = this.firstPermittedIndex();
      this.loadProducts(this.getSelectedSection());
      this.render();
      this.startTicking();
      UserManager.getUser(player).setOpenNewGUI(true);
      player.openInventory(this.inventory);
   }

   /** Keeps %nextRotation% on rotating section icons live while the menu is open. */
   private void startTicking() {
      boolean rotating = false;

      for (String sectionId : this.sectionIds) {
         SectionItem sectionItem = this.plugin.getSectionItem(sectionId);
         if (sectionItem != null && sectionItem.isRotating()) {
            rotating = true;
            break;
         }
      }

      if (rotating) {
         this.scheduleRotationTick(0L);
      }
   }

   private void scheduleRotationTick(long delayTicks) {
      this.plugin.runTaskLaterFor(() -> {
         if (this.inventory.getViewers().isEmpty()) {
            return;
         }

         for (Map.Entry<Integer, String> entry : this.slotToSection.entrySet()) {
            SectionItem sectionItem = this.plugin.getSectionItem(entry.getValue());
            ItemStack itemStack = this.inventory.getItem(entry.getKey());
            if (sectionItem != null && sectionItem.isRotating() && itemStack != null) {
               sectionItem.updateRotating(itemStack);
               this.inventory.setItem(entry.getKey(), itemStack);
            }
         }

         this.scheduleRotationTick(20L);
      }, this.player, delayTicks);
   }

   private ShopSection getSelectedSection() {
      return this.plugin.getSection(this.sectionIds.get(this.selectedIndex));
   }

   private boolean canOpen(int index) {
      ShopSection section = this.plugin.getSection(this.sectionIds.get(index));
      return section != null && PermissionsCache.hasPermission(this.player, "OnyxShop.shop." + section.getSection().toLowerCase());
   }

   private int firstPermittedIndex() {
      for (int index = 0; index < this.sectionIds.size(); index++) {
         if (this.canOpen(index)) {
            return index;
         }
      }

      return 0;
   }

   private int stepPermitted(int delta) {
      int index = this.selectedIndex;

      for (int step = 0; step < this.sectionIds.size(); step++) {
         index = CarouselWindow.step(index, this.sectionIds.size(), delta);
         if (this.canOpen(index)) {
            return index;
         }
      }

      return this.selectedIndex;
   }

   private void render() {
      this.slotToSection.clear();
      ItemStack pane = this.pane();
      boolean multiple = this.sectionIds.size() > 1;
      this.inventory.setItem(PREV_SLOT, multiple ? this.named(Material.ARROW, Lang.PREVIOUS_PAGE.get().getLegacy()) : pane);
      this.inventory.setItem(NEXT_SLOT, multiple ? this.named(Material.ARROW, Lang.NEXT_PAGE.get().getLegacy()) : pane);

      int[] window = CarouselWindow.window(this.selectedIndex, this.sectionIds.size());

      for (int index = 0; index < CarouselWindow.VISIBLE; index++) {
         int slot = 1 + index;
         int sectionIndex = window[index];
         if (sectionIndex < 0) {
            this.inventory.setItem(slot, pane);
         } else {
            String sectionId = this.sectionIds.get(sectionIndex);
            this.inventory.setItem(slot, this.plugin.getSectionItem(sectionId).getItem(this.player));
            this.slotToSection.put(slot, sectionId);
         }
      }

      this.renderProducts();
      for (int slot = 45; slot < SIZE; slot++) {
         if (slot != PAGE_PREV_SLOT && slot != PAGE_INFO_SLOT && slot != PAGE_NEXT_SLOT && slot != CLOSE_SLOT) {
            this.inventory.setItem(slot, pane);
         }
      }

      this.inventory.setItem(PAGE_PREV_SLOT, this.productPage > 1 ? this.named(Material.ARROW, Lang.PREVIOUS_PAGE.get().getLegacy()) : pane);
      this.inventory.setItem(PAGE_INFO_SLOT, this.named(Material.NETHER_STAR, Lang.CURRENT_PAGE.get().getLegacy() + " " + this.productPage + "/" + this.productPages()));
      this.inventory.setItem(PAGE_NEXT_SLOT, this.productPage < this.productPages() ? this.named(Material.ARROW, Lang.NEXT_PAGE.get().getLegacy()) : pane);
      this.inventory.setItem(CLOSE_SLOT, this.named(Material.BARRIER, Lang.CANCEL.get().getLegacy()));
   }

   private void renderProducts() {
      ShopSection section = this.getSelectedSection();
      if (section == null || !this.canOpen(this.selectedIndex)) {
         for (int index = 0; index < PRODUCT_SLOTS; index++) {
            this.inventory.setItem(PRODUCT_START + index, new ItemStack(Material.AIR));
         }

         return;
      }

      int start = (this.productPage - 1) * PRODUCT_SLOTS;

      for (int index = 0; index < PRODUCT_SLOTS; index++) {
         int slot = PRODUCT_START + index;
         int productIndex = start + index;
         if (section == null || productIndex >= this.productIds.size()) {
            this.inventory.setItem(slot, new ItemStack(Material.AIR));
            continue;
         }

         String itemId = this.productIds.get(productIndex);
         DisplayItem displayItem = this.plugin.getDisplayItem(section.getSection(), itemId);
         if (displayItem instanceof ShopItem) {
            this.inventory.setItem(slot, section.updateItem(this.player, (ShopItem)displayItem));
         } else {
            ItemStack itemStack = this.productStacks.get(itemId);
            this.inventory.setItem(slot, itemStack == null ? new ItemStack(Material.AIR) : itemStack);
         }
      }
   }

   private void loadProducts(ShopSection section) {
      this.productIds.clear();
      this.productStacks.clear();
      this.productPage = 1;
      if (section == null) {
         return;
      }

      for (int page = 1; page <= section.getPages(); page++) {
         ShopPageItems pageItems = section.getShopPageItems(page);
         if (pageItems == null) {
            continue;
         }

         List<String> order = pageItems.getItemOrder();
         Map<Integer, ItemStack> stacks = pageItems.getItems();

         for (int index = 0; index < order.size(); index++) {
            String itemId = order.get(index);
            if (itemId == null) {
               continue;
            }

            this.productIds.add(itemId);
            ItemStack itemStack = stacks.get(index);
            if (itemStack != null) {
               this.productStacks.put(itemId, itemStack);
            }
         }
      }
   }

   /**
    * Handles a click on carousel controls. Returns {@code false} only for product slots,
    * which the caller routes through the normal shop item pipeline.
    */
   public boolean click(Player player, int slot) {
      int size = this.sectionIds.size();

      if (slot == PREV_SLOT || slot == NEXT_SLOT) {
         if (size > 1) {
            int index = this.stepPermitted(slot == PREV_SLOT ? -1 : 1);
            if (index != this.selectedIndex) {
               this.selectedIndex = index;
               this.loadProducts(this.getSelectedSection());
               this.render();
               this.plugin.getSoundEffects().changePage(player);
            }
         }

         return true;
      }

      if (slot >= 1 && slot <= 7) {
         String sectionId = this.slotToSection.get(slot);
         if (sectionId != null) {
            int index = this.sectionIds.indexOf(sectionId);
            if (index >= 0 && this.canOpen(index)) {
               this.selectedIndex = index;
               this.loadProducts(this.getSelectedSection());
               this.render();
               this.plugin.getSoundEffects().changePage(player);
            } else if (index >= 0) {
               SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS_TO_OPEN_SHOP.get());
            }
         }

         return true;
      }

      if (slot == PAGE_PREV_SLOT) {
         if (this.productPage > 1) {
            this.productPage--;
            this.render();
            this.plugin.getSoundEffects().changePage(player);
         }

         return true;
      }

      if (slot == PAGE_NEXT_SLOT) {
         if (this.productPage < this.productPages()) {
            this.productPage++;
            this.render();
            this.plugin.getSoundEffects().changePage(player);
         }

         return true;
      }

      if (slot == CLOSE_SLOT) {
         UserManager.getUser(player).setOpenNewGUI(true);
         player.closeInventory();
         return true;
      }

      return slot < PRODUCT_START || slot > PRODUCT_END;
   }

   private int productPages() {
      return Math.max(1, (this.productIds.size() + PRODUCT_SLOTS - 1) / PRODUCT_SLOTS);
   }

   private ItemStack pane() {
      return this.named(Material.BLACK_STAINED_GLASS_PANE, " ");
   }

   private ItemStack named(Material material, String name) {
      ItemStack itemStack = new ItemStack(material);
      ItemMeta itemMeta = itemStack.getItemMeta();
      if (itemMeta != null) {
         this.plugin.getMetaUtils().setRawDisplayName(itemMeta, name);
         itemStack.setItemMeta(itemMeta);
      }

      return itemStack;
   }

   @Override
   public String getSection() {
      return this.sectionIds.get(this.selectedIndex);
   }

   @Override
   public String getItem(int slot) {
      if (!this.canOpen(this.selectedIndex)) {
         return null;
      }

      int index = slot - PRODUCT_START;
      if (index < 0 || index >= PRODUCT_SLOTS) {
         return null;
      }

      index += (this.productPage - 1) * PRODUCT_SLOTS;
      return index < this.productIds.size() ? this.productIds.get(index) : null;
   }

   @Override
   public int getPage() {
      return this.productPage;
   }

   @Override
   public boolean isDisabledBackButton() {
      return false;
   }

   @Override
   public Inventory getInventory() {
      return this.inventory;
   }
}
