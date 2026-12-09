package com.onyxshop.providers.economys;

import com.onyxshop.OnyxShop;
import com.onyxshop.util.exceptions.EconomyLoadException;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.economys.formatter.PriceFormatter;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Economy provider backed by the player's vanilla experience points.
 *
 * Reads and writes experience totals through the player object, so it must be
 * called on the server thread. Currency strings come from
 * {@code economy.currency-formats.exp} in config.yml.
 */
public class ExpEconomy implements EconomyProvider {
   private String friendly;
   private String singular;
   private String plural;
   private final boolean decimal = false;
   private boolean wait = false;
   private PriceFormatter.Format priceFormat;

   public ExpEconomy() {
   }

   @Override
   public void setup(OnyxShop plugin) throws EconomyLoadException {
      String pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.exp");
      this.formatSingular(pathIgnoreCase);
      this.formatPlural(pathIgnoreCase);
      this.friendly = ChatUtil.formatColors(
         ConfigManager.getConfig()
            .getString(pathIgnoreCase + ".friendly", Lang.XP_CURRENCY_NAME_PLURAL.get().getLegacy())
            .replace("%translations-exp-currency-name-plural%", Lang.XP_CURRENCY_NAME_PLURAL.get().getLegacy())
      );
      this.priceFormat = PriceFormatter.getFormatter(pathIgnoreCase);
      SendMessage.infoMessage("Successfully enabled EXP points economy");
   }

   @Override
   public double getBalance(OfflinePlayer offlinePlayer) {
      return this.getTotalExperience((Player)offlinePlayer);
   }

   @Override
   public void depositBalance(OfflinePlayer offlinePlayer, double balance) {
      this.setTotalExperience((Player)offlinePlayer, this.getTotalExperience((Player)offlinePlayer) + (int)Math.round(balance));
   }

   @Override
   public boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance) {
      Player player = (Player)offlinePlayer;
      int amount = (int)Math.round(balance);
      if (amount <= 0) {
         return true;
      }

      int totalExperience = this.getTotalExperience(player);
      if (totalExperience < amount) {
         // setTotalExperience would zero the player's XP and still report success.
         return false;
      }

      this.setTotalExperience(player, totalExperience - amount);
      return true;
   }

   @Override
   public EcoType getType() {
      return new EcoType(EconomyType.EXP);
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

   private void formatSingular(String configPath) {
      String currencyName = ChatUtil.formatColors(
         ConfigManager.getConfig()
            .getString(configPath + ".singular", Lang.XP_CURRENCY_NAME_SINGULAR.get().getLegacy())
            .replace("%translations-exp-currency-name-singular%", Lang.XP_CURRENCY_NAME_SINGULAR.get().getLegacy())
      );
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.singular = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy();
         } else {
            this.singular = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy();
         }
      } else {
         this.singular = Lang.CURRENCYSYMBOL.get().getLegacy();
      }
   }

   private void formatPlural(String configPath) {
      String currencyName = ChatUtil.formatColors(
         ConfigManager.getConfig()
            .getString(configPath + ".plural", Lang.XP_CURRENCY_NAME_PLURAL.get().getLegacy())
            .replace("%translations-exp-currency-name-plural%", Lang.XP_CURRENCY_NAME_PLURAL.get().getLegacy())
      );
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.plural = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy();
         } else {
            this.plural = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy();
         }
      } else {
         this.plural = Lang.CURRENCYSYMBOL.get().getLegacy();
      }
   }

   private boolean isSymbol(String currencyName) {
      return currencyName.chars().count() == 1L;
   }

   private void setTotalExperience(Player player, int amount) {
      player.setExp(0.0F);
      player.setLevel(0);
      player.setTotalExperience(0);
      int remaining = amount;

      while (remaining > 0) {
         int expAtLevel = this.getExpAtLevel(player);
         remaining -= expAtLevel;
         if (remaining >= 0) {
            player.giveExp(expAtLevel);
         } else {
            remaining += expAtLevel;
            player.giveExp(remaining);
            remaining = 0;
         }
      }
   }

   private int getExpAtLevel(Player player) {
      return this.getExpAtLevel(player.getLevel());
   }

   private int getExpAtLevel(int level) {
      if (level <= 15) {
         return 2 * level + 7;
      } else {
         return level >= 16 && level <= 30 ? 5 * level - 38 : 9 * level - 158;
      }
   }

   private int getExpToLevel(int experience) {
      int level = 0;

      int totalExperience;
      for (totalExperience = 0; level < experience; level++) {
         totalExperience += this.getExpAtLevel(level);
      }

      if (totalExperience < 0) {
         totalExperience = Integer.MAX_VALUE;
      }

      return totalExperience;
   }

   private int getTotalExperience(Player player) {
      int totalExperience = Math.round(this.getExpAtLevel(player) * player.getExp());
      int level = player.getLevel();

      while (level > 0) {
         totalExperience += this.getExpAtLevel(--level);
      }

      if (totalExperience < 0) {
         totalExperience = Integer.MAX_VALUE;
      }

      return totalExperience;
   }

   private int getExpUntilNextLevel(Player player) {
      int experienceInLevel = Math.round(this.getExpAtLevel(player) * player.getExp());
      int level = player.getLevel();
      return this.getExpAtLevel(level) - experienceInLevel;
   }
}
