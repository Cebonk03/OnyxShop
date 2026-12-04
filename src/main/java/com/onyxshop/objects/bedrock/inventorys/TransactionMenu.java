package com.onyxshop.objects.bedrock.inventorys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.CreateItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.TransactionItem;
import com.onyxshop.objects.TransactionMenus;
import com.onyxshop.objects.bedrock.BedrockInventory;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.Transaction;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.form.CustomForm.Builder;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

/**
* Bedrock form version of the buy/sell confirmation screen, including the amount slider
* and currency toggle.
*/
public class TransactionMenu extends BedrockInventory {
   private final com.onyxshop.objects.TransactionMenu menu;
   private final ShopItem shopItem;
   private final boolean buy;
   private final Transaction.Type type;
   private final List<EcoType> currencyTypes;
   private final boolean showCurrencyDropdown;
   private Integer currencySlot;

   public TransactionMenu(boolean gridForm, com.onyxshop.objects.TransactionMenu transactionMenu) {
      super(gridForm ? TransactionMenus.getSize(transactionMenu.getTransactionType()) : 0);
      this.menu = transactionMenu;
      this.shopItem = transactionMenu.getShopItem();
      this.buy = transactionMenu.getTransactionMode() == Transaction.Mode.BUY;
      this.type = transactionMenu.getTransactionType();
      this.currencyTypes = transactionMenu.isAPricing() ? (this.buy ? this.shopItem.getABuyPrice().getTypes() : this.shopItem.getASellPrice().getTypes()) : null;
      this.showCurrencyDropdown = this.currencyTypes != null && !transactionMenu.isAllPrices() && this.currencyTypes.size() > 1;
   }

   @Override
   public void openForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer) {
      this.p = player;
      int size = plugin.allowIllegalStacks ? 64 : this.shopItem.getItemToGive().getMaxStackSize();
      int maxAmount = this.buy
         ? (this.shopItem.getMaxBuy() > 0 ? this.shopItem.getMaxBuy() : size)
         : (this.shopItem.getMaxSell() > 0 ? this.shopItem.getMaxSell() : size);
      int minAmount = this.buy ? Math.max(1, this.shopItem.getMinBuy()) : Math.max(1, this.shopItem.getMinSell());
      if (minAmount > maxAmount) {
         minAmount = maxAmount;
      }

      int stepAmount = 1;
      if (this.shopItem.isFixedStackSize()) {
         minAmount = this.shopItem.getSmallestStackSize(minAmount);
         maxAmount = this.shopItem.getLargestStackSize(maxAmount);
         if (minAmount > maxAmount) {
            minAmount = maxAmount;
         }

         stepAmount = this.shopItem.getFixedStackSize();
      }

      int sliderMinAmount = minAmount;
      int sliderMaxAmount = maxAmount;
      int initialAmount = Math.max(
         minAmount, Math.min(maxAmount, this.shopItem.isFixedStackSize() ? this.shopItem.getClosestStackSize(this.menu.getAmount()) : this.menu.getAmount())
      );
      Builder builder = (Builder)CustomForm.builder().title(this.menu.getInvTitle().getBedrockLegacy());
      builder.label(this.getFormattedPrice(player, initialAmount));
      builder.slider(Lang.SELECTED_AMOUNT.get(player).getBedrockLegacy(), minAmount, maxAmount, stepAmount, initialAmount);
      byte dropdownIndex = -1;
      if (this.showCurrencyDropdown) {
         ArrayList currencyNames = new ArrayList();

         for (EcoType ecoType : this.currencyTypes) {
            currencyNames.add(plugin.getEcoHandler().getEcon(ecoType).getFriendly());
         }

         int index = Math.max(0, this.currencyTypes.indexOf(this.menu.getCurrentEcoType()));
         builder.dropdown(Lang.CHANGE_CURRENCY.get(player).getBedrockLegacy(), currencyNames, index);
         dropdownIndex = 2;
      }

      byte finalDropdownIndex = dropdownIndex;
      builder.validResultHandler(element -> {
         if (finalDropdownIndex != -1) {
            this.menu.setEcoType(this.currencyTypes.get(element.asDropdown(finalDropdownIndex)));
         }

         int selectedAmount = Math.max(sliderMinAmount, Math.min(sliderMaxAmount, Math.round(element.asSlider(1))));
         this.menu.setAmount(selectedAmount);
         this.complete(plugin, player);
      });
      floodgatePlayer.sendForm(builder);
   }

   private String getFormattedPrice(Player player, int price) {
      Map map = this.buy
         ? (
            this.menu.isAPricing()
               ? this.shopItem.getABuyPrice().getBuyPrices(this.menu.getCurrentEcoType(), player, price, this.shopItem.getBuyModifiers())
               : Collections.singletonMap(this.menu.getCurrentEcoType(), this.shopItem.getBuyPrice(player, price))
         )
         : (
            this.menu.isAPricing()
               ? this.shopItem.getASellPrice().getSellPrices(this.menu.getCurrentEcoType(), player, price, this.shopItem.getSellModifiers())
               : Collections.singletonMap(this.menu.getCurrentEcoType(), this.shopItem.getSellPrice(player, price))
         );
      return OnyxShop.getInstance().formatPrices(null, map, this.menu.isAllPrices());
   }

   @Override
   public void openGridForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick) {
      this.p = player;
      this.buildGridForm(plugin, player, floodgatePlayer, doubleClick);
   }

   private void buildGridForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick) {
      HashMap map = new HashMap();
      HashMap texturesBySlot = new HashMap();
      HashSet<Integer> fillSlots = new HashSet<>();
      HashSet selectedSlots = new HashSet();

      for (TransactionItem transactionItem : TransactionMenus.getItems(this.type)) {
         ItemStack itemStack = transactionItem.getItem(this.shopItem, player, this.type, this.menu.getCurrentEcoType(), this.menu.getTotalAmount());
         boolean isFillItem = transactionItem.getType() == CreateItem.TransactionItemType.FILLITEM;
         boolean isSelectedItem = transactionItem.getType() == CreateItem.TransactionItemType.SELECTED_ITEM;

         for (int slot : transactionItem.getSlots()) {
            if (slot >= 0 && slot < this.items.length) {
               map.put(slot, itemStack);
               texturesBySlot.put(slot, transactionItem.getBedrockTexture());
               if (isFillItem) {
                  fillSlots.add(slot);
               }

               if (isSelectedItem) {
                  selectedSlots.add(slot);
               }
            }
         }
      }

      this.currencySlot = null;
      if (this.showCurrencyDropdown && !fillSlots.isEmpty()) {
         this.currencySlot = Collections.min(fillSlots);
         fillSlots.remove(this.currencySlot);
         map.put(this.currencySlot, this.getCurrencyToggleItem(plugin));
      }

      org.geysermc.cumulus.form.SimpleForm.Builder builder = (org.geysermc.cumulus.form.SimpleForm.Builder)SimpleForm.builder()
         .title(this.getTitle(this.menu.getInvTitle(), this.items.length, 99, doubleClick));

      for (int index = 0; index < this.items.length; index++) {
         ItemStack itemStack = (ItemStack)map.get(index);
         if (itemStack == null) {
            builder.button("null");
         } else {
            this.addGridItem(
               builder, itemStack, fillSlots.contains(index), index, false, selectedSlots.contains(index) ? this.shopItem.getBedrockTexture() : (String)texturesBySlot.get(index)
            );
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

   private void reopenGridForm(
      org.geysermc.cumulus.form.SimpleForm.Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick, int selectedSlot, int lastClickedSlot
   ) {
      if (doubleClick && selectedSlot != lastClickedSlot) {
         builder = (org.geysermc.cumulus.form.SimpleForm.Builder)SimpleForm.builder().title(this.getTitle(this.menu.getInvTitle(), this.items.length, selectedSlot, doubleClick));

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
      org.geysermc.cumulus.form.SimpleForm.Builder clickableBuilder = builder;
      builder.validResultHandler(element -> {
         int id = element.clickedButtonId();
         if (this.items[id] != null) {
            this.handleClick(clickableBuilder, plugin, player, floodgatePlayer, id, handlerLastClickedSlot, doubleClick);
         }
      });
      floodgatePlayer.sendForm(builder);
   }

   private void handleClick(
      org.geysermc.cumulus.form.SimpleForm.Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, int clickedSlot, int lastClickedSlot, boolean doubleClick
   ) {
      if (doubleClick && lastClickedSlot != clickedSlot) {
         this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, clickedSlot, lastClickedSlot);
      } else if (this.items[clickedSlot].isFillItem()) {
         this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastClickedSlot);
      } else if (this.currencySlot != null && clickedSlot == this.currencySlot) {
         this.toggleCurrency();
         this.buildGridForm(plugin, player, floodgatePlayer, doubleClick);
      } else {
         TransactionItem transactionItem = TransactionMenus.getItemFromSlot(this.type, clickedSlot);
         if (!this.handleAction(plugin, player, transactionItem)) {
            this.buildGridForm(plugin, player, floodgatePlayer, doubleClick);
         }
      }
   }

   private void toggleCurrency() {
      int index = this.currencyTypes.indexOf(this.menu.getCurrentEcoType());
      this.menu.setEcoType(this.currencyTypes.get((index + 1) % this.currencyTypes.size()));
   }

   private ItemStack getCurrencyToggleItem(OnyxShop plugin) {
      ItemStack itemStack = new ItemStack(Material.COMPASS);
      ItemMeta itemMeta = itemStack.getItemMeta();
      plugin.getMetaUtils().setDisplayName(itemMeta, Lang.CHANGE_CURRENCY.get(this.p));
      plugin.getMetaUtils()
         .setLore(
            itemMeta,
            Collections.singletonList(
               Lang.CURRENT_CURRENCY.get(this.p).replace("%currency%", plugin.getEcoHandler().getEcon(this.menu.getCurrentEcoType()).getFriendly())
            )
         );
      itemStack.setItemMeta(itemMeta);
      return itemStack;
   }

   private boolean handleAction(OnyxShop plugin, Player player, TransactionItem transactionItem) {
      if (transactionItem == null) {
         return false;
      } else {
         switch (transactionItem.getAction().type) {
            case BACK:
               if (this.type != Transaction.Type.BUY_STACKS_SCREEN) {
                  com.onyxshop.objects.shops.ShopSection section = plugin.getSection(this.shopItem.section);
                  section.openShopSection(player, section.getPageForShopItem(this.shopItem.itemLoc), this.menu.isDisabledBackButton(), this.menu.getRootSection());
                  plugin.getSoundEffects().useBackButton(player);
               } else {
                  new com.onyxshop.objects.TransactionMenu(
                        player,
                        this.shopItem,
                        this.menu.getRootSection(),
                        this.menu.isDisabledBackButton(),
                        this.menu.getTransactionMode(),
                        Transaction.Type.BUY_SCREEN,
                        this.menu.getAmount()
                     )
                     .open(false);
               }

               return true;
            case COMMAND:
               List<String> clickCommands = transactionItem.getClickCommands();
               if (!clickCommands.isEmpty()) {
                  clickCommands.forEach(entry -> CommandHelper.executeCommand(null, player, entry));
               }

               return false;
            case INSTA_BUY:
            case INSTA_SELL:
               this.menu.setAmount(transactionItem.getItem().getAmount());
            case CONFIRM_TRANSACTION:
               this.complete(plugin, player);
               return true;
            case SELL_ALL:
               plugin.menuHandler.completeSellAll(this.menu, player);
               return true;
            case OPEN_BUY_STACKS:
               if (!this.shopItem.isMaxBuy(this.menu.getMaxStackSize()) && this.shopItem.isAllowQuantity()) {
                  new com.onyxshop.objects.TransactionMenu(
                        player,
                        this.shopItem,
                        this.menu.getRootSection(),
                        this.menu.isDisabledBackButton(),
                        Transaction.Mode.BUY,
                        Transaction.Type.BUY_STACKS_SCREEN,
                        this.menu.getAmount()
                     )
                     .open(false);
                  return true;
               }

               return false;
            case NONE:
               return false;
            default:
               this.menu.updateAmount(transactionItem.getAction());
               return false;
         }
      }
   }

   private void complete(OnyxShop plugin, Player player) {
      if (this.menu.isAPricing()) {
         plugin.menuHandler.completeTransactionA(this.menu, player);
      } else {
         plugin.menuHandler.completeTransaction(this.menu, player);
      }
   }
}
