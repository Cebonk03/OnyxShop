package com.onyxshop.providers.economys;

import java.util.HashMap;
import java.util.List;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.OnyxShop;
import com.onyxshop.events.delayed.DelayedItemProvider;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.economys.formatter.PriceFormatter;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.ItemFormat;
import com.onyxshop.util.XMaterial;
import com.onyxshop.util.exceptions.EconomyLoadException;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Economy provider backed by items in the player's inventory.
 *
 * Balances are the total number of matching items (a configured material plus
 * ignored NBT tags); deposits/withdrawals add or remove those items. Must run on the
 * server thread because it mutates live inventories and can drop overflow items.
 */
public class ItemEconomy implements EconomyProvider, DelayedItemProvider {
   private ItemStack item;
   private List<String> iTags;
   private final ItemFormat itemFormat;
   private String friendly;
   private String singular;
   private String plural;
   private OnyxShop plugin;
   private boolean skull;
   private final boolean decimal = false;
   private boolean wait = false;
   private boolean RGB;
   private PriceFormatter.Format priceFormat;

   public ItemEconomy(String itemId, String configPath, int amount) {
      this.itemFormat = new ItemFormat(itemId, configPath, amount);
   }

   @Override
   public void load() throws EconomyLoadException {
      this.itemFormat.load();
      if (this.itemFormat.getItem() == null) {
         throw new EconomyLoadException(this.itemFormat.getErrorMessage());
      } else {
         this.wait = false;
         this.setup(this.plugin);
      }
   }

   @Override
   public void setup(OnyxShop plugin) throws EconomyLoadException {
      this.plugin = plugin;
      if (this.itemFormat.getItem() == null) {
         String errorMessage = this.itemFormat.getErrorMessage();
         if (errorMessage.contains("Item provider not enabled yet!")) {
            this.wait = true;
         } else {
            throw new EconomyLoadException(errorMessage);
         }
      } else {
         this.item = this.itemFormat.getItem();
         this.iTags = this.itemFormat.getiTags();

         try {
            if (XMaterial.matchXMaterial(this.item.getType()) == XMaterial.PLAYER_HEAD) {
               this.iTags.add("SkullOwner::Id");
            }
         } catch (IllegalArgumentException exception) {
         }

         SendMessage.infoMessage("Successfully loaded item economy '" + this.itemFormat.getId() + "'");
         if (!this.iTags.isEmpty()) {
            SendMessage.logDebugMessage("Ignored tags: " + String.join(", ", this.iTags));
         }

         String pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.item:" + this.itemFormat.getId());
         if (!ConfigManager.getConfig().contains(pathIgnoreCase)) {
            pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.item");
         }

         String materialName = plugin.getMaterialName(this.item.getType().toString());
         String itemId = this.item.hasItemMeta() && this.item.getItemMeta().hasDisplayName() ? this.item.getItemMeta().getDisplayName() : materialName;
         this.formatSingular(pathIgnoreCase, itemId, materialName);
         this.formatPlural(pathIgnoreCase, itemId, materialName);
         this.RGB = ChatUtil.hasRGB(this.singular) || ChatUtil.hasRGB(this.plural);
         this.friendly = ChatUtil.formatColors(
            ConfigManager.getConfig().getString(pathIgnoreCase + ".friendly", itemId).replace("%material-name%", materialName).replace("%item-name%", itemId)
         );
         this.priceFormat = PriceFormatter.getFormatter(pathIgnoreCase);
      }
   }

   @Override
   public double getBalance(OfflinePlayer offlinePlayer) {
      try {
         return this.getItems((Player)offlinePlayer);
      } catch (ClassCastException exception) {
         SendMessage.warnMessage("Error occurred while retrieving item balance from " + offlinePlayer.getName());
         exception.printStackTrace();
         return 0.0;
      }
   }

   private int getItems(Player player) {
      int totalAmount = 0;

      for (int slot = 0; slot < 36; slot++) {
         ItemStack itemStack = player.getInventory().getItem(slot);
         if (itemStack != null && !itemStack.getType().equals(Material.AIR) && this.equals(itemStack)) {
            totalAmount += itemStack.getAmount();
         }
      }

      return totalAmount;
   }

   @Override
   public void depositBalance(OfflinePlayer offlinePlayer, double balance) {
      try {
         HashMap<Integer, ItemStack> overflowItems = ((Player)offlinePlayer).getInventory().addItem(this.getItems(Math.round(balance)));
         if (!overflowItems.isEmpty()) {
            for (ItemStack itemStack : overflowItems.values()) {
               ((Player)offlinePlayer).getWorld().dropItem(((Player)offlinePlayer).getLocation(), itemStack);
            }

            SendMessage.chatToPlayer((Player)offlinePlayer, Lang.NOT_ENOUGH_SPACE_INSIDE_INVENTORY.get());
         }
      } catch (ClassCastException exception) {
         SendMessage.warnMessage("Error occurred while depositing item economy to " + offlinePlayer.getName());
         exception.printStackTrace();
      }
   }

   private ItemStack[] getItems(double amount) {
      ItemStack[] stacks = new ItemStack[(int)Math.ceil(amount / this.item.getMaxStackSize())];
      int remaining = (int)Math.round(amount);

      for (int slot = 0; slot < stacks.length; slot++) {
         int size = Math.min(remaining, this.item.getMaxStackSize());
         ItemStack itemStack = new ItemStack(this.item);
         itemStack.setAmount(size);
         stacks[slot] = itemStack;
         remaining -= size;
      }

      return stacks;
   }

   @Override
   public boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance) {
      int remaining = (int)Math.round(balance);
      if (remaining <= 0) {
         return true;
      }

      HashMap<Integer, ItemStack> snapshot = new HashMap<>();
      try {
         for (int slot = 0; slot < 36; slot++) {
            ItemStack itemStack = ((Player)offlinePlayer).getInventory().getItem(slot);
            if (itemStack != null && !itemStack.getType().equals(Material.AIR) && this.equals(itemStack)) {
               snapshot.putIfAbsent(slot, new ItemStack(itemStack));
               if (itemStack.getAmount() > remaining) {
                  itemStack.setAmount(itemStack.getAmount() - remaining);
                  remaining = 0;
                  break;
               }

               remaining -= itemStack.getAmount();
               ((Player)offlinePlayer).getInventory().clear(slot);
            }
         }

         if (remaining > 0) {
            // The caller may not have pre-checked the balance. Restore every touched slot so a
            // failed withdrawal cannot consume part of the item currency for free.
            snapshot.forEach((slot, itemStack) -> ((Player)offlinePlayer).getInventory().setItem(slot, itemStack));
            return false;
         }
      } catch (ClassCastException exception) {
         SendMessage.warnMessage("Error occurred while withdrawing item economy from " + offlinePlayer.getName());
         exception.printStackTrace();
         return false;
      }

      return true;
   }

   private boolean equals(ItemStack itemStack) {
      return this.iTags.isEmpty() ? this.item.isSimilar(itemStack) : this.plugin.versionHandler.isSimilar(itemStack, this.item, this.iTags);
   }

   @Override
   public EcoType getType() {
      return new EcoType(EconomyType.ITEM, this.itemFormat.getFormat());
   }

   @Override
   public String getPlural() {
      return this.plural;
   }

   @Override
   public String getSingular() {
      return this.singular;
   }

   @Override
   public String getFriendly() {
      return this.friendly;
   }

   @Override
   public boolean isDecimal() {
      return false;
   }

   @Override
   public boolean doWait() {
      return this.wait;
   }

   @Override
   public double round(double amount) {
      return this.priceFormat.round(amount);
   }

   @Override
   public String formatPrice(double price) {
      return this.priceFormat.format(this, price);
   }

   @Override
   public void formatPlaceholders() {
      this.singular = PlaceholderAPIHook.translate(null, this.singular);
      this.plural = PlaceholderAPIHook.translate(null, this.plural);
      this.friendly = PlaceholderAPIHook.translate(null, this.friendly);
   }

   @Override
   public String getPath() {
      return this.itemFormat.getPath();
   }

   public ItemStack getItem() {
      return this.item;
   }

   private void formatSingular(String configPath, String itemName, String materialName) {
      String format = ConfigManager.getConfig().getString(configPath + ".singular", itemName);
      format = ChatUtil.formatColors(format.replace("%material-name%", materialName).replace("%item-name%", itemName));
      if (this.isSymbol(ChatColor.stripColor(format))) {
         this.singular = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", format).getLegacy();
      } else {
         this.singular = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", format).getLegacy();
      }
   }

   private void formatPlural(String configPath, String itemName, String materialName) {
      String format = ConfigManager.getConfig().getString(configPath + ".plural", itemName);
      format = ChatUtil.formatColors(format.replace("%material-name%", materialName).replace("%item-name%", itemName));
      if (this.isSymbol(ChatColor.stripColor(format))) {
         this.plural = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", format).getLegacy();
      } else {
         this.plural = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", format).getLegacy();
      }
   }

   private boolean isSymbol(String currencyName) {
      return currencyName.chars().count() == 1L;
   }
}
