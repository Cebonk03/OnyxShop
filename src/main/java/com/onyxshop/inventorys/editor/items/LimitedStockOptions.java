package com.onyxshop.inventorys.editor.items;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
import com.onyxshop.inventorys.editor.ItemEditor;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Screen for editing the global or per-player stock limit, timer and frequency of an item.
 */
public class LimitedStockOptions extends ItemEditor {
   private final ShopItem item;
   private final LimitedStockOptions.Type type;

   public LimitedStockOptions(Player player, ShopItem shopItem, LimitedStockOptions.Type type) {
      this.item = shopItem;
      this.type = type;
      this.initInventory(player);
      this.fillInventory();
      this.open(player);
   }

   private void initInventory(Player player) {
      this.inv = OnyxShop.getInstance()
         .getMetaUtils()
         .createInventory(
            this,
            18,
            TitleManager.get(
               this.type == LimitedStockOptions.Type.GLOBAL ? TitleManager.Menu.ITEM_EDITOR_GLOBAL_STOCK : TitleManager.Menu.ITEM_EDITOR_PLAYER_STOCK, player
            )
         );
      ConfigurationSection section = ConfigManager.getShop(this.item.section).getConfigurationSection("pages." + this.item.itemLoc);
      com.onyxshop.methodes.ItemEditor.Option option = this.type == LimitedStockOptions.Type.GLOBAL
         ? com.onyxshop.methodes.ItemEditor.Option.GLOBAL_STOCK_LIMIT
         : com.onyxshop.methodes.ItemEditor.Option.PLAYER_STOCK_LIMIT;
      com.onyxshop.methodes.ItemEditor.Option timerOption = this.type == LimitedStockOptions.Type.GLOBAL
         ? com.onyxshop.methodes.ItemEditor.Option.GLOBAL_STOCK_TIMER
         : com.onyxshop.methodes.ItemEditor.Option.PLAYER_STOCK_TIMER;
      com.onyxshop.methodes.ItemEditor.Option frequencyOption = this.type == LimitedStockOptions.Type.GLOBAL
         ? com.onyxshop.methodes.ItemEditor.Option.GLOBAL_STOCK_FREQUENCY
         : com.onyxshop.methodes.ItemEditor.Option.PLAYER_STOCK_FREQUENCY;
      ItemBuilder itemBuilder = new ItemBuilder((this.type == LimitedStockOptions.Type.GLOBAL ? XMaterial.ENDER_CHEST : XMaterial.CHEST).parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", option.getName()));
      if (section.contains(option.getKey())) {
         itemBuilder.withLore(Lang.CURRENT_VALUE.get().replace("%option%", option.getName()).getLegacy() + ChatColor.GREEN + section.getInt(option.getKey()));
      }

      this.inv.setItem(0, this.setEditOption(itemBuilder.build(), option));
      ItemBuilder timerBuilder = new ItemBuilder(XMaterial.CLOCK.parseItem());
      if (section.contains(frequencyOption.getKey())) {
         List<Translatable> multiple = Lang.DISABLED_OPTION_CONFLICT.getMultiple();
         List<Translatable> resolved = new ArrayList<>();
         for (Translatable entry : multiple) {
            resolved.add(entry.replace("%option%", timerOption.getName()).replace("%option2%", frequencyOption.getName()));
         }

         timerBuilder.setCDisplayName(resolved.get(0));
         timerBuilder.setCLore(resolved.size() > 0 ? resolved.subList(1, resolved.size()) : resolved);
         this.inv.setItem(1, timerBuilder.build());
      } else {
         timerBuilder.setDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", timerOption.getName()));
         if (section.getString(timerOption.getKey()) != null) {
            timerBuilder.withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", timerOption.getName()) + ChatColor.GREEN + section.getString(timerOption.getKey()));
         }

         this.inv.setItem(1, this.setEditOption(timerBuilder.build(), timerOption));
      }

      ItemBuilder frequencyBuilder = new ItemBuilder(XMaterial.DAYLIGHT_DETECTOR.parseItem());
      if (section.contains(timerOption.getKey())) {
         List<Translatable> multiple = Lang.DISABLED_OPTION_CONFLICT.getMultiple();
         List<Translatable> resolved = new ArrayList<>();
         for (Translatable entry : multiple) {
            resolved.add(entry.replace("%option%", frequencyOption.getName()).replace("%option2%", timerOption.getName()));
         }

         frequencyBuilder.setCDisplayName(resolved.get(0));
         frequencyBuilder.setCLore(resolved.size() > 0 ? resolved.subList(1, resolved.size()) : resolved);
         this.inv.setItem(2, frequencyBuilder.build());
      } else {
         frequencyBuilder.setDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", frequencyOption.getName()));
         if (section.getString(frequencyOption.getKey()) != null) {
            frequencyBuilder.withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", frequencyOption.getName()) + ChatColor.GREEN + section.getString(frequencyOption.getKey()));

            try {
               LinkedList shopIds = OnyxShop.getInstance().getScheduleManager().validate(section.getString(frequencyOption.getKey()));
               if (!shopIds.isEmpty()) {
                  frequencyBuilder.addLore(" ");
                  frequencyBuilder.addLore(ChatColor.GREEN + "Next schedule times(up to 5):");

                  for (int size = 0; size < shopIds.size(); size++) {
                     frequencyBuilder.addLore(ChatColor.GRAY + "-" + ChatColor.GREEN + " " + TimeUtils.getDateTime(((Date)shopIds.get(size)).getTime()));
                  }
               }
            } catch (RuntimeException exception) {
            }
         }

         this.inv.setItem(2, this.setEditOption(frequencyBuilder.build(), frequencyOption));
      }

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

   public static enum Type {
      GLOBAL,
      PLAYER;

      private Type() {
      }
   }
}
