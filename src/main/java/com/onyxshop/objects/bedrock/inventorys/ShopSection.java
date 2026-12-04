package com.onyxshop.objects.bedrock.inventorys;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ActionItem;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.bedrock.BedrockInventory;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.PermissionsCache;
import com.onyxshop.util.Transaction;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.form.SimpleForm.Builder;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

/**
* Bedrock form version of a shop section page, with the same navbar and item-click
* behaviour as the chest GUI.
*/
public class ShopSection extends BedrockInventory {
   private final com.onyxshop.objects.shops.ShopSection section;
   private final int page;
   private final boolean disabledBackButton;
   private final String rootSection;
   private final Map<Integer, ItemStack> pageContents;
   private final List<String> itemOrder;
   private final ItemStack fillItem;
   private final Translatable title;
   private final int size;
   private final boolean navBarEnabled;
   private String[] buttonItemLoc;

   public ShopSection(
      boolean gridForm,
      com.onyxshop.objects.shops.ShopSection section,
      int page,
      boolean disabledBackButton,
      String rootSection,
      Map<Integer, ItemStack> map,
      List<String> itemOrder,
      ItemStack itemStack,
      Translatable title,
      int size,
      boolean navBarEnabled
   ) {
      super(gridForm ? size : countButtons(itemOrder, size, navBarEnabled));
      this.section = section;
      this.page = page;
      this.disabledBackButton = disabledBackButton;
      this.rootSection = rootSection;
      this.pageContents = map;
      this.itemOrder = itemOrder;
      this.fillItem = itemStack;
      this.title = title;
      this.size = size;
      this.navBarEnabled = navBarEnabled;
   }

   private static int countButtons(List<String> itemOrder, int amount, boolean navBarEnabled) {
      int contentSlots = navBarEnabled ? amount - 9 : amount;
      int buttonCount = 0;

      for (int size = 0; size < contentSlots && size < itemOrder.size(); size++) {
         if (itemOrder.get(size) != null) {
            buttonCount++;
         }
      }

      return buttonCount + (navBarEnabled ? 9 : 0);
   }

   public String getSection() {
      return this.section.getSection();
   }

   public int getPage() {
      return this.page;
   }

   public int getAllPages() {
      return this.section.getPages();
   }

   public boolean isDisabledBackButton() {
      return this.disabledBackButton;
   }

   public boolean isSubSection() {
      return this.rootSection != null;
   }

   public String getRootSection() {
      return this.rootSection;
   }

   @Override
   public void openForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer) {
      this.p = player;
      Builder builder = (Builder)SimpleForm.builder().title(this.title.getBedrockLegacy());
      this.buttonItemLoc = new String[this.items.length];
      int size = this.navBarEnabled ? this.size - 9 : this.size;
      int buttonIndex = 0;

      for (int index = 0; index < size && index < this.itemOrder.size(); index++) {
         String itemId = this.itemOrder.get(index);
         ItemStack itemStack = itemId == null ? null : this.pageContents.get(index);
         if (itemStack != null) {
            this.buttonItemLoc[buttonIndex] = itemId;
            this.addItem(builder, itemStack, buttonIndex++, this.getBedrockTexture(itemId));
         }
      }

      int itemButtonCount = buttonIndex;
      if (this.navBarEnabled) {
         ItemStack[] shopNavBar = plugin.navBar.getShopNavBar(this.getSection(), player, this.page, this.getAllPages());
         String[] shopNavTextures = plugin.navBar.getShopNavTextures(this.getSection(), this.page, this.getAllPages());

         for (int index = 0; index < shopNavBar.length; index++) {
            if (shopNavBar[index] != null) {
               this.addItem(builder, shopNavBar[index], buttonIndex++, shopNavTextures[index]);
            }
         }
      }

      builder.validResultHandler(element -> {
         int id = element.clickedButtonId();
         if (this.items[id] != null) {
            if (this.navBarEnabled && id >= itemButtonCount) {
               if (!plugin.navBar.execute(this, player, id - itemButtonCount, this.page)) {
                  this.openForm(plugin, player, floodgatePlayer);
               }
            } else {
               if (!this.handleItemClick(plugin, player, floodgatePlayer, this.buttonItemLoc[id])) {
                  this.openForm(plugin, player, floodgatePlayer);
               }
            }
         }
      });
      floodgatePlayer.sendForm(builder);
   }

   @Override
   public void openGridForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick) {
      this.p = player;
      this.buildGridForm(plugin, player, floodgatePlayer, doubleClick);
   }

   private void buildGridForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick) {
      Builder builder = (Builder)SimpleForm.builder().title(this.getTitle(this.title, this.size, 99, doubleClick));
      int size = this.navBarEnabled ? this.size - 9 : this.size;

      for (int index = 0; index < size; index++) {
         ItemStack itemStack = this.pageContents.get(index);
         if (itemStack == null) {
            if (this.fillItem != null) {
               this.addGridItem(builder, this.fillItem, true, index, false);
            } else {
               builder.button("null");
            }
         } else {
            this.addGridItem(builder, itemStack, false, index, false, this.getBedrockTexture(this.itemOrder.get(index)));
         }
      }

      if (this.navBarEnabled) {
         int navBarStartSlot = this.size - 9;
         ItemStack[] shopNavBar = plugin.navBar.getShopNavBar(this.getSection(), player, this.page, this.getAllPages());
         String[] shopNavTextures = plugin.navBar.getShopNavTextures(this.getSection(), this.page, this.getAllPages());

         for (int index = 0; index < shopNavBar.length; index++) {
            if (shopNavBar[index] != null && shopNavBar[index].getType() != Material.AIR) {
               this.addGridItem(builder, shopNavBar[index], false, navBarStartSlot, false, shopNavTextures[index]);
            } else {
               builder.button("null");
            }

            navBarStartSlot++;
         }
      }

      builder.validResultHandler(element -> {
         int id = element.clickedButtonId();
         if (this.items[id] != null) {
            this.handleClick(builder, plugin, player, floodgatePlayer, id, -1, doubleClick);
         }
      });
      floodgatePlayer.sendForm(builder);
   }

   private void reopenGridForm(Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick, int selectedSlot, int lastClickedSlot) {
      if (doubleClick && selectedSlot != lastClickedSlot) {
         builder = (Builder)SimpleForm.builder().title(this.getTitle(this.title, this.size, selectedSlot, doubleClick));

         for (int index = 0; index < this.items.length; index++) {
            if (this.items[index] != null) {
               this.readdGridItem(builder, index, selectedSlot == index);
            } else {
               builder.button("null");
            }
         }

         lastClickedSlot = selectedSlot;
      }

      int handlerLastClickedSlot = lastClickedSlot;
      Builder clickableBuilder = builder;
      builder.validResultHandler(element -> {
         int id = element.clickedButtonId();
         if (this.items[id] != null) {
            this.handleClick(clickableBuilder, plugin, player, floodgatePlayer, id, handlerLastClickedSlot, doubleClick);
         }
      });
      floodgatePlayer.sendForm(builder);
   }

   private void handleClick(Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, int clickedSlot, int lastClickedSlot, boolean doubleClick) {
      if (doubleClick && lastClickedSlot != clickedSlot) {
         this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, clickedSlot, lastClickedSlot);
      } else if (this.items[clickedSlot].isFillItem()) {
         this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastClickedSlot);
      } else if (this.navBarEnabled && clickedSlot >= this.size - 9 && clickedSlot <= this.size - 1) {
         if (!plugin.navBar.execute(this, player, clickedSlot - (this.size - 9), this.page)) {
            this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastClickedSlot);
         }
      } else {
         if (!this.handleItemClick(plugin, player, floodgatePlayer, this.itemOrder.get(clickedSlot))) {
            this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastClickedSlot);
         }
      }
   }

   private String getBedrockTexture(String itemLoc) {
      DisplayItem displayItem = itemLoc == null ? null : this.section.getDisplayItem(this.getSection() + "." + itemLoc);
      return displayItem instanceof ShopItem ? ((ShopItem)displayItem).getBedrockTexture() : null;
   }

   private boolean handleItemClick(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, String itemId) {
      if (itemId == null) {
         return false;
      } else {
         DisplayItem displayItem = this.section.getDisplayItem(this.getSection() + "." + itemId);
         if (displayItem == null) {
            return false;
         } else if (displayItem instanceof ActionItem) {
            return plugin.navBar.execute(this, player, ((ActionItem)displayItem).getAction(), this.page);
         } else if (displayItem.hasItemError()) {
            SendMessage.chatToPlayer(player, Lang.ITEM_ERROR.get(player));
            return false;
         } else if (!displayItem.canPurchase(player, "shop", false) || !plugin.menuHandler.isAllowedGamemode(player)) {
            return false;
         } else if (!displayItem.meetsRequirements(player, false)) {
            return false;
         } else {
            if (displayItem.isClickCommand() && plugin.commandItems) {
               CommandHelper.executeCommandItem(displayItem, player, CommandType.CLICK);
            }

            ShopItem shopItem = (ShopItem)displayItem;
            if (shopItem.isLinked()) {
               if (PermissionsCache.hasPermission(player, "OnyxShop.shop." + shopItem.getSubSection().toLowerCase())) {
                  plugin.getSection(shopItem.getSubSection()).openShopSection(player, this.disabledBackButton, shopItem.section);
               } else {
                  SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS_TO_OPEN_SHOP.get(player));
               }

               return true;
            } else if (!shopItem.isDisplayItem() && (shopItem.isBuyAble() || shopItem.isSellAble())) {
               this.openItemActionForm(plugin, player, floodgatePlayer, shopItem);
               return true;
            } else {
               return false;
            }
         }
      }
   }

   private void openItemActionForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, ShopItem shopItem) {
      String displayname = shopItem.getDisplayname();
      if (shopItem.hasCustomName()) {
         displayname = plugin.getMetaUtils().getDisplayName(shopItem.getShopItem().getItemMeta()).getBedrockLegacy();
      }

      Builder builder = (Builder)SimpleForm.builder().title(displayname);
      ArrayList<Runnable> clickActions = new ArrayList<>();
      if (shopItem.isBuyAble()) {
         builder.button(Lang.BUY.get(player).getBedrockLegacy());
         clickActions.add(() -> this.executeBuy(plugin, player, shopItem));
      }

      if (shopItem.isSellAble()) {
         builder.button(Lang.SELL.get(player).getBedrockLegacy());
         clickActions.add(() -> this.executeSell(plugin, player, shopItem));
         if (plugin.MMB) {
            builder.button(Lang.SELL_ALL.get(player).getBedrockLegacy());
            clickActions.add(() -> this.executeSellAll(plugin, player, shopItem));
         }
      }

      builder.button(Lang.BACK.get(player).getBedrockLegacy());
      clickActions.add(() -> this.refresh(plugin, player));
      builder.validResultHandler(element -> ((Runnable)clickActions.get(element.clickedButtonId())).run());
      floodgatePlayer.sendForm(builder);
   }

   private void executeBuy(OnyxShop plugin, Player player, ShopItem shopItem) {
      if (shopItem.getMaxBuy() == -1) {
         if (shopItem.isABuyPricing()) {
            plugin.menuHandler.purchaseItemA(player, shopItem);
         } else {
            plugin.menuHandler.purchaseItem(player, shopItem);
         }

         this.refresh(plugin, player);
      } else {
         new com.onyxshop.objects.TransactionMenu(
               player, shopItem, this.rootSection, this.disabledBackButton, Transaction.Mode.BUY, Transaction.Type.BUY_SCREEN, 1
            )
            .open(false);
      }
   }

   private void executeSell(OnyxShop plugin, Player player, ShopItem shopItem) {
      if (shopItem.getMaxSell() == -1) {
         if (shopItem.isASellPricing()) {
            plugin.menuHandler.sellItemA(player, shopItem, shopItem.getStackSize());
         } else {
            plugin.menuHandler.sellItem(player, shopItem, shopItem.getStackSize());
         }

         this.refresh(plugin, player);
      } else {
         new com.onyxshop.objects.TransactionMenu(
               player, shopItem, this.rootSection, this.disabledBackButton, Transaction.Mode.SELL, Transaction.Type.SELL_SCREEN, 1
            )
            .open(false);
      }
   }

   private void executeSellAll(OnyxShop plugin, Player player, ShopItem shopItem) {
      if (shopItem.isASellPricing()) {
         plugin.menuHandler.sellItemA(player, shopItem, Integer.MAX_VALUE);
      } else {
         plugin.menuHandler.sellItem(player, shopItem, Integer.MAX_VALUE);
      }

      this.refresh(plugin, player);
   }

   private void refresh(OnyxShop plugin, Player player) {
      plugin.getSection(this.getSection()).openShopSection(player, this.page, this.disabledBackButton, this.rootSection);
   }
}
