package com.onyxshop.objects.bedrock;

import com.onyxshop.OnyxShop;
import com.onyxshop.files.Translatable;
import com.onyxshop.util.MetaUtils;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.geysermc.cumulus.form.SimpleForm.Builder;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.cumulus.util.FormImage.Type;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

/**
* Base class for Bedrock (Geyser/Floodgate) form screens. Subclasses build the form and
* return it to the manager, which opens it for the player.
*/
public abstract class BedrockInventory {
   public final BedrockInventory.FormItem[] items;
   public Player p;
   private static final String TEXTURE_PREFIX = ":texture:";

   public BedrockInventory(int slotCount) {
      this.items = new BedrockInventory.FormItem[slotCount];
   }

   public BedrockInventory.FormItem[] getItems() {
      return this.items;
   }

   public abstract void openForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer);

   public abstract void openGridForm(OnyxShop plugin, Player player, FloodgatePlayer floodgatePlayer, boolean doubleClick);

   public String getTitle(Translatable guiTitle, int page, int totalPages, boolean doubleClick) {
      String totalPagesPadded = String.format("%02d", totalPages);
      String pagePadded = String.format("%02d", page);
      String bedrockLegacy = guiTitle.getBedrockLegacy();
      String textureName = "default";
      int index = bedrockLegacy.indexOf(":texture:");
      if (index != -1) {
         int textureStart = index + ":texture:".length();
         int textureEnd = bedrockLegacy.indexOf(58, textureStart);
         if (textureEnd != -1) {
            String textureValue = bedrockLegacy.substring(textureStart, textureEnd);
            if (!textureValue.isEmpty()) {
               textureName = textureValue;
            }

            bedrockLegacy = bedrockLegacy.substring(0, index) + bedrockLegacy.substring(textureEnd + 1);
         }
      }

      return textureField(textureName)
         + "§"
         + totalPagesPadded.charAt(0)
         + "§"
         + totalPagesPadded.charAt(1)
         + "§E§S§G§U§I§"
         + pagePadded.charAt(0)
         + "§"
         + pagePadded.charAt(1)
         + (doubleClick ? "§k§r" : "§r§r")
         + "§r"
         + bedrockLegacy;
   }

   public static String textureField(String textureName) {
      if (textureName == null || textureName.isEmpty()) {
         textureName = "default";
      }

      if (textureName.length() > 16) {
         textureName = textureName.substring(0, 16);
      }

      StringBuilder builder = new StringBuilder(textureName);

      while (builder.length() < 16) {
         builder.append('?');
      }

      return builder.toString();
   }

   public String buildTooltip(ItemStack itemStack, boolean detailed) {
      int displayAmount = Math.min(Math.max(itemStack.getAmount(), 1), 99);
      StringBuilder builder = new StringBuilder(detailed ? String.format("stack#%02ddur#00§r", displayAmount) : "");
      MetaUtils metaUtils = OnyxShop.getInstance().getMetaUtils();
      ItemMeta itemMeta = itemStack.hasItemMeta() ? itemStack.getItemMeta() : null;
      if (itemMeta != null && itemMeta.hasDisplayName()) {
         builder.append(metaUtils.getDisplayName(itemMeta).getBedrockLegacy());
      } else {
         builder.append(OnyxShop.getInstance().getMaterialName(itemStack.getType().name()));
      }

      if (detailed && itemMeta != null && itemMeta.hasLore()) {
         for (Translatable loreLine : metaUtils.getLore(itemMeta)) {
            builder.append('\n').append(loreLine.getBedrockLegacy());
         }
      }

      return builder.toString();
   }

   public Builder addGridItem(Builder builder, ItemStack itemStack, boolean fillSlot, int slot, boolean detailed) {
      return this.addGridItem(builder, itemStack, fillSlot, slot, detailed, null);
   }

   public Builder addGridItem(Builder builder, ItemStack itemStack, boolean fillSlot, int slot, boolean detailed, String itemId) {
      BedrockInventory.FormItem formItem = new BedrockInventory.FormItem(itemStack, fillSlot, itemId, true);
      if (formItem.icon != null) {
         builder.button(formItem.getTooltip(detailed), Type.PATH, formItem.icon);
      } else {
         builder.button(formItem.getTooltip(detailed));
      }

      this.items[slot] = formItem;
      return builder;
   }

   public Builder readdGridItem(Builder builder, int slot, boolean customTooltip) {
      if (this.items[slot].icon != null) {
         builder.button(this.items[slot].getTooltip(customTooltip), FormImage.of(Type.PATH, this.items[slot].icon));
      } else {
         builder.button(this.items[slot].getTooltip(customTooltip), (FormImage)null);
      }

      return builder;
   }

   public Builder addItem(Builder builder, ItemStack itemStack, int slot) {
      return this.addItem(builder, itemStack, slot, null);
   }

   public Builder addItem(Builder builder, ItemStack itemStack, int slot, String itemId) {
      this.items[slot] = new BedrockInventory.FormItem(itemStack, false, itemId, false);
      if (this.items[slot].icon != null) {
         builder.button(this.items[slot].tooltip, FormImage.of(Type.PATH, this.items[slot].icon));
      } else {
         builder.button(this.items[slot].tooltip);
      }

      return builder;
   }

   /**
   * One button in a Bedrock form: its icon, tooltip lines, action, and whether it is a fill
   * item or a patched inventory slot.
   */
   public class FormItem {
      private final String tooltip;
      private final String icon;
      private final boolean fillItem;

      public FormItem(ItemStack itemStack, boolean fillSlot, String itemId, boolean detailed) {
         this.tooltip = BedrockInventory.this.buildTooltip(itemStack, detailed);
         this.icon = itemId != null ? itemId : (detailed ? BedrockItemIcons.getIcon(itemStack, BedrockInventory.this.p) : BedrockItemIcons.getTexturePath(itemStack));
         this.fillItem = fillSlot;
      }

      public String getTooltip(boolean customTooltip) {
         return customTooltip ? this.tooltip + "§1§3§3§7" : this.tooltip;
      }

      public String getIcon() {
         return this.icon;
      }

      public boolean isFillItem() {
         return this.fillItem;
      }
   }
}
