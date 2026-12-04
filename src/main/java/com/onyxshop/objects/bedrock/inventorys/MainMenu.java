package com.onyxshop.objects.bedrock.inventorys;

import java.util.LinkedHashSet;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.SectionItem;
import com.onyxshop.objects.bedrock.BedrockInventory;
import com.onyxshop.providers.TitleManager;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.form.SimpleForm.Builder;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

/**
* Bedrock form version of the main shop menu, listing the configured sections as buttons.
*/
public class MainMenu extends BedrockInventory {
   private static final Set<String> SECTIONS = getSections();

   public MainMenu(OnyxShop plugin, boolean doubleClick) {
      super(doubleClick ? plugin.mainMenuSize : SECTIONS.size() + (plugin.navBar.isEnableMainNav() ? 9 : 0));
   }

   @Override
   public void openForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer) {
      this.p = player;
      Builder builder = (Builder)SimpleForm.builder().title(TitleManager.get(TitleManager.Menu.MAIN_MENU, player).getBedrockLegacy());
      String[] sectionNames = new String[this.items.length];
      int sectionCount = 0;

      for (String sectionId : SECTIONS) {
         SectionItem sectionItem = plugin.getSectionItem(sectionId);
         if (sectionItem != null && (!sectionItem.isHideIfNoPerms() || PermissionsCache.hasPermission(player, "OnyxShop.shop." + sectionId.toLowerCase()))) {
            sectionNames[sectionCount] = sectionId;
            this.addItem(builder, sectionItem.getItem(player), sectionCount++, sectionItem.getBedrockTexture());
         }
      }

      int navBarStart = sectionCount;
      if (plugin.navBar.isEnableMainNav()) {
         ItemStack[] mainMenuNavBar = plugin.navBar.getMainMenuNavBar(player);
         String[] mainMenuNavTextures = plugin.navBar.getMainMenuNavTextures();

         for (int navBarIndex = 0; navBarIndex < mainMenuNavBar.length; navBarIndex++) {
            if (mainMenuNavBar[navBarIndex] != null) {
               this.addItem(builder, mainMenuNavBar[navBarIndex], sectionCount++, mainMenuNavTextures[navBarIndex]);
            }
         }
      }

      builder.validResultHandler(element -> {
         int buttonId = element.clickedButtonId();
         if (this.items[buttonId] != null) {
            if (!plugin.navBar.isEnableMainNav() || buttonId < navBarStart) {
               String sectionId = sectionNames[buttonId];
               if (sectionId != null && plugin.getSections().containsKey(sectionId)) {
                  if (PermissionsCache.hasPermission(player, "OnyxShop.shop." + sectionId.toLowerCase())) {
                     com.onyxshop.objects.shops.ShopSection section = plugin.getSection(sectionId);
                     if (!section.isCommandItem()) {
                        section.openShopSection(player, false);
                     } else {
                        section.getClickCommands().forEach(entry -> CommandHelper.executeCommand(null, player, entry));
                        if (!section.isCloseMenu()) {
                           this.openForm(plugin, player, floodgatePlayer);
                        }
                     }

                     plugin.getSoundEffects().openShop(player);
                  } else if (!plugin.getSectionItem(sectionId).isHideIfNoPerms()) {
                     SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS_TO_OPEN_SHOP.get(player));
                  }
               }
            } else if (!plugin.navBar.execute(this, player, buttonId - navBarStart)) {
               this.openForm(plugin, player, floodgatePlayer);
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
      Builder builder = (Builder)SimpleForm.builder().title(this.getTitle(TitleManager.get(TitleManager.Menu.MAIN_MENU, player), this.items.length, 99, doubleClick));

      for (int index = 0; index < (plugin.navBar.isEnableMainNav() ? this.items.length - 9 : this.items.length); index++) {
         String mainMenuSectionForSlot = plugin.getMainMenuSectionForSlot(index);
         SectionItem sectionItem = mainMenuSectionForSlot == null ? null : plugin.getSectionItem(mainMenuSectionForSlot);
         if (mainMenuSectionForSlot == null || sectionItem == null || sectionItem.isHideIfNoPerms() && !PermissionsCache.hasPermission(player, "OnyxShop.shop." + mainMenuSectionForSlot.toLowerCase())) {
            if (plugin.createItem.fillItem != null && index < (plugin.navBar.isEnableMainNav() ? this.items.length - 9 : this.items.length)) {
               this.addGridItem(builder, plugin.createItem.fillItem, true, index, false);
            } else {
               builder.button("null");
            }
         } else {
            this.addGridItem(builder, sectionItem.getItem(player), false, index, false, sectionItem.getBedrockTexture());
         }
      }

      if (plugin.navBar.isEnableMainNav()) {
         int navBarStart = this.items.length - 9;
         ItemStack[] mainMenuNavBar = plugin.navBar.getMainMenuNavBar(player);
         String[] mainMenuNavTextures = plugin.navBar.getMainMenuNavTextures();

         for (int index = 0; index < mainMenuNavBar.length; index++) {
            if (mainMenuNavBar[index] != null) {
               this.addGridItem(builder, mainMenuNavBar[index], false, navBarStart, false, mainMenuNavTextures[index]);
            } else {
               builder.button("null");
            }

            navBarStart++;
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

   private void reopenGridForm(Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick, int page, int lastSlot) {
      if (doubleClick && page != lastSlot) {
         builder = (Builder)SimpleForm.builder().title(this.getTitle(TitleManager.get(TitleManager.Menu.MAIN_MENU, player), this.items.length, page, doubleClick));

         for (int index = 0; index < this.items.length; index++) {
            if (this.items[index] != null) {
               this.readdGridItem(builder, index, page == index);
            } else {
               builder.button("null");
            }
         }

         lastSlot = page;
      }

      int handlerLastClickedSlot = lastSlot;
      Builder clickableBuilder = builder;
      builder.validResultHandler(element -> {
         int buttonId = element.clickedButtonId();
         if (this.items[buttonId] != null) {
            this.handleClick(clickableBuilder, plugin, player, floodgatePlayer, buttonId, handlerLastClickedSlot, doubleClick);
         }
      });
      floodgatePlayer.sendForm(builder);
   }

   private void handleClick(Builder builder, OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, int slotIndex, int lastSlot, boolean doubleClick) {
      if (doubleClick && lastSlot != slotIndex) {
         this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, slotIndex, lastSlot);
      } else {
         if (this.items[slotIndex].isFillItem()) {
            this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastSlot);
         }

         if (!plugin.navBar.isEnableMainNav() || slotIndex < this.items.length - 9 || slotIndex > this.items.length - 1) {
            String mainMenuSectionForSlot = plugin.getMainMenuSectionForSlot(slotIndex);
            if (mainMenuSectionForSlot != null && plugin.getSections().containsKey(mainMenuSectionForSlot)) {
               if (PermissionsCache.hasPermission(player, "OnyxShop.shop." + mainMenuSectionForSlot.toLowerCase())) {
                  com.onyxshop.objects.shops.ShopSection section = plugin.getSection(mainMenuSectionForSlot);
                  if (!section.isCommandItem()) {
                     section.openShopSection(player, false);
                  } else {
                     section.getClickCommands().forEach(entry -> CommandHelper.executeCommand(null, player, entry));
                     if (!section.isCloseMenu()) {
                        this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastSlot);
                     }
                  }

                  plugin.getSoundEffects().openShop(player);
               } else if (!plugin.getSectionItem(mainMenuSectionForSlot).isHideIfNoPerms()) {
                  SendMessage.chatToPlayer(player, Lang.NO_PERMISSIONS_TO_OPEN_SHOP.get(player));
               }
            }
         } else if (!plugin.navBar.execute(this, player, slotIndex - (this.items.length - 9))) {
            this.reopenGridForm(builder, plugin, player, floodgatePlayer, doubleClick, 99, lastSlot);
         }
      }
   }

   private static Set<String> getSections() {
      LinkedHashSet sectionIds = new LinkedHashSet();

      for (int size = 0; size < OnyxShop.getInstance().mainMenuSize; size++) {
         String mainMenuSectionForSlot = OnyxShop.getInstance().getMainMenuSectionForSlot(size);
         if (mainMenuSectionForSlot != null) {
            sectionIds.add(mainMenuSectionForSlot);
         }
      }

      return sectionIds;
   }
}
