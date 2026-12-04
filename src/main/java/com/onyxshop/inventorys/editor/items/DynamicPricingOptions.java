package com.onyxshop.inventorys.editor.items;

import java.util.Collections;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.inventorys.editor.ItemEditor;
import com.onyxshop.methodes.CalculateAmount;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Screen for editing an item's dynamic-pricing options (maximum stock and enable flag).
 */
public class DynamicPricingOptions extends ItemEditor {
   private final ShopItem item;

   public DynamicPricingOptions(Player player, ShopItem shopItem) {
      this.item = shopItem;
      this.initInventory(player);
      this.fillInventory();
      this.open(player);
   }

   private void initInventory(Player player) {
      this.inv = OnyxShop.getInstance().getMetaUtils().createInventory(this, 18, TitleManager.get(TitleManager.Menu.ITEM_EDITOR_DYNAMIC_PRICING, player));
      int maxStock = ConfigManager.getShop(this.item.section)
         .getInt(
            "pages." + this.item.itemLoc + "." + com.onyxshop.methodes.ItemEditor.Option.DYNAMIC_PRICING_MAX_STOCK.getKey(),
            OnyxShop.getInstance().getDynamicPricingProvider().getMaxStock(this.item.getItemPath())
         );
      ItemBuilder itemBuilder = new ItemBuilder(XMaterial.CHEST.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_DYNAMIC_PRICING_MAX_STOCK.get()))
         .withLore(Lang.CURRENT_VALUE.get().replace("%option%", Lang.OPTION_DYNAMIC_PRICING_MAX_STOCK.get()).builder().append(String.valueOf(maxStock)).build())
         .addLore(
            CalculateAmount.splitLongString(
               ChatColor.WHITE
                  + "Lower values mean faster dynamic price changes, higher values will require the item to be purchased/sold more for price changes to occur."
            )
         );
      this.inv
         .setItem(
            1,
            this.setEditOption(
               this.setNBTString(itemBuilder.build(), "value", String.valueOf(maxStock)), com.onyxshop.methodes.ItemEditor.Option.DYNAMIC_PRICING_MAX_STOCK
            )
         );
      boolean pricingEnabled = ConfigManager.getShop(this.item.section)
         .getBoolean(
            "pages." + this.item.itemLoc + "." + com.onyxshop.methodes.ItemEditor.Option.DYNAMIC_PRICING_ENABLE.getKey(),
            this.item.isDynamicPricing()
         );
      ItemBuilder pricingToggleBuilder = new ItemBuilder(XMaterial.LEVER.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_DYNAMIC_PRICING_ENABLE.get()))
         .withCLore(
            Collections.singletonList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_DYNAMIC_PRICING_ENABLE.get())
                  .builder()
                  .color((char)(pricingEnabled ? 'a' : 'c'))
                  .append(pricingEnabled ? "true" : "false")
                  .build()
            )
         );
      if (pricingEnabled) {
         pricingToggleBuilder.withEnchantGlint();
      }

      this.inv
         .setItem(
            0,
            this.setEditOption(
               this.setNBTString(pricingToggleBuilder.build(), "value", String.valueOf(pricingEnabled)), com.onyxshop.methodes.ItemEditor.Option.DYNAMIC_PRICING_ENABLE
            )
         );
      this.inv.setItem(9, OnyxShop.getInstance().createItem.getPlayerReminder(player, false));
      this.inv.setItem(17, new ItemBuilder(Material.BARRIER).withDisplayName(Lang.BACK.get()).build());
   }

   private ItemStack setNBTString(ItemStack itemStack, String nbtKey, String nbtValue) {
      return OnyxShop.getInstance().versionHandler.setOnyxNbtString(itemStack, nbtKey, nbtValue);
   }

   private ItemStack setEditOption(ItemStack itemStack, com.onyxshop.methodes.ItemEditor.Option option) {
      return OnyxShop.getInstance().versionHandler.setEditOption(itemStack, option.getKey());
   }

   public ShopItem getItem() {
      return this.item;
   }
}
