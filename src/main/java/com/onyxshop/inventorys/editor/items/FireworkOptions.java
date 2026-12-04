package com.onyxshop.inventorys.editor.items;

import java.util.ArrayList;
import java.util.Collections;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.inventorys.editor.ItemEditor;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.util.FireworkUtil;
import com.onyxshop.util.ItemBuilder;
import com.onyxshop.util.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Screen for editing firework-specific item options (duration, colors, fade colors,
 * flicker, trail and shape).
 */
public class FireworkOptions extends ItemEditor {
   private final ShopItem item;

   public FireworkOptions(Player player, ShopItem shopItem) {
      this.item = shopItem;
      this.initInventory(player);
      this.fillInventory();
      this.open(player);
   }

   private void initInventory(Player player) {
      this.inv = OnyxShop.getInstance().getMetaUtils().createInventory(this, 18, TitleManager.get(TitleManager.Menu.ITEM_EDITOR_FIREWORK, player));
      int duration = ConfigManager.getShop(this.item.section).getInt("pages." + this.item.itemLoc + ".duration", 1);
      ItemBuilder itemBuilder = new ItemBuilder(XMaterial.GUNPOWDER.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_DURATION.get()))
         .withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", Lang.OPTION_FIREWORK_DURATION.get().getLegacy()) + ChatColor.GREEN + duration)
         .setAmount(duration);
      this.inv
         .setItem(
            0,
            this.setEditOption(
               this.setNBTString(itemBuilder.build(), "value", String.valueOf(duration)), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_DURATION
            )
         );
      ItemBuilder colorBuilder = new ItemBuilder(XMaterial.BLUE_DYE.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_COLORS.get()));
      if (!ConfigManager.getShop(this.item.section).getStringList("pages." + this.item.itemLoc + ".colors").isEmpty()) {
         ArrayList loreLines = new ArrayList();
         loreLines.add(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", Lang.OPTION_FIREWORK_COLORS.get().getLegacy()));
         ConfigManager.getShop(this.item.section).getStringList("pages." + this.item.itemLoc + ".colors").forEach(entry -> {
            if (FireworkUtil.FireworkColor.matchColor(entry) != null) {
               if (OnyxShop.getInstance().version >= 116) {
                  loreLines.add("- " + net.md_5.bungee.api.ChatColor.of(FireworkUtil.FireworkColor.matchColor(entry).getColor()) + entry);
               } else {
                  loreLines.add("- " + entry);
               }
            }
         });
         colorBuilder.setLore(loreLines);
      }

      this.inv.setItem(1, this.setEditOption(colorBuilder.build(), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_COLORS));
      ItemBuilder fadeColorBuilder = new ItemBuilder(XMaterial.GREEN_DYE.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_FADE_COLORS.get()));
      if (!ConfigManager.getShop(this.item.section).getStringList("pages." + this.item.itemLoc + ".fade-colors").isEmpty()) {
         ArrayList fadeLoreLines = new ArrayList();
         fadeLoreLines.add(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", Lang.OPTION_FIREWORK_FADE_COLORS.get().getLegacy()));
         ConfigManager.getShop(this.item.section).getStringList("pages." + this.item.itemLoc + ".fade-colors").forEach(entry -> {
            if (FireworkUtil.FireworkColor.matchColor(entry) != null) {
               if (OnyxShop.getInstance().version >= 116) {
                  fadeLoreLines.add("- " + net.md_5.bungee.api.ChatColor.of(FireworkUtil.FireworkColor.matchColor(entry).getColor()) + entry);
               } else {
                  fadeLoreLines.add("- " + entry);
               }
            }
         });
         fadeColorBuilder.setLore(fadeLoreLines);
      }

      this.inv.setItem(2, this.setEditOption(fadeColorBuilder.build(), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_FADE_COLORS));
      boolean flicker = ConfigManager.getShop(this.item.section).getBoolean("pages." + this.item.itemLoc + ".flicker", false);
      ItemBuilder flickerBuilder = new ItemBuilder(flicker ? XMaterial.GLOWSTONE_DUST.parseItem() : XMaterial.GUNPOWDER.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_FLICKER.get()))
         .withCLore(
            Collections.singletonList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_FIREWORK_FLICKER.get())
                  .builder()
                  .color((char)(flicker ? 'a' : 'c'))
                  .append(flicker ? "true" : "false")
                  .build()
            )
         );
      this.inv
         .setItem(
            3,
            this.setEditOption(
               this.setNBTString(flickerBuilder.build(), "value", String.valueOf(flicker)), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_FLICKER
            )
         );
      boolean trail = ConfigManager.getShop(this.item.section).getBoolean("pages." + this.item.itemLoc + ".trail");
      ItemBuilder trailBuilder = new ItemBuilder(trail ? XMaterial.DIAMOND_BLOCK.parseItem() : XMaterial.DIAMOND.parseItem())
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_TRAIL.get()))
         .withCLore(
            Collections.singletonList(
               Lang.CURRENT_VALUE
                  .get()
                  .replace("%option%", Lang.OPTION_FIREWORK_TRAIL.get())
                  .builder()
                  .color((char)(trail ? 'a' : 'c'))
                  .append(trail ? "true" : "false")
                  .build()
            )
         );
      this.inv
         .setItem(
            4,
            this.setEditOption(
               this.setNBTString(trailBuilder.build(), "value", String.valueOf(trail)), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_TRAIL
            )
         );
      String shape = ConfigManager.getShop(this.item.section).getString("pages." + this.item.itemLoc + ".shape", "BALL");
      ItemBuilder shapeBuilder = new ItemBuilder(
            shape.equalsIgnoreCase("BALL_LARGE")
               ? XMaterial.FIRE_CHARGE.parseItem()
               : (
                  shape.equalsIgnoreCase("STAR")
                     ? XMaterial.GOLD_NUGGET.parseItem()
                     : (
                        shape.equalsIgnoreCase("BURST")
                           ? XMaterial.FEATHER.parseItem()
                           : (shape.equalsIgnoreCase("CREEPER") ? XMaterial.CREEPER_HEAD.parseItem() : XMaterial.FIREWORK_STAR.parseItem())
                     )
               )
         )
         .withDisplayName(Lang.EDIT_OPTION_OF_ITEM.get().replace("%option%", Lang.OPTION_FIREWORK_SHAPE.get()))
         .withLore(Lang.CURRENT_VALUE.get().getLegacy().replace("%option%", Lang.OPTION_FIREWORK_SHAPE.get().getLegacy()) + ChatColor.GREEN + shape);
      this.inv
         .setItem(5, this.setEditOption(this.setNBTString(shapeBuilder.build(), "value", shape), com.onyxshop.methodes.ItemEditor.Option.FIREWORK_SHAPE));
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
