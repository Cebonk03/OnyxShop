package com.onyxshop.providers.economys;

import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.economys.formatter.PriceFormatter;
import com.onyxshop.util.ChatUtil;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.EconomyType;
import com.onyxshop.util.exceptions.EconomyLoadException;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import su.nightexpress.coinsengine.api.CoinsEngineAPI;
import su.nightexpress.coinsengine.api.currency.Currency;
import su.nightexpress.coinsengine.data.impl.CoinsUser;

/**
 * Economy provider bridging the CoinsEngine user-data API.
 *
 * Balances are read synchronously through the user manager; deposits and withdrawals
 * are persisted with {@code saveAsync}, so the call returns before the save lands.
 * Currency strings come from {@code economy.currency-formats.excellent-economy[:currency]}.
 */
public class CoinsEngineEconomyV2 implements EconomyProvider {
   private String currency;
   private Currency cur;
   private String friendly;
   private String singular;
   private String plural;
   private boolean decimal;
   private boolean wait = false;
   private PriceFormatter.Format priceFormat;

   public CoinsEngineEconomyV2(String currencyId) throws EconomyLoadException {
      if (!currencyId.isEmpty()) {
         this.currency = currencyId;
      }
   }

   @Override
   public void setup(OnyxShop plugin) throws EconomyLoadException {
      if (!plugin.getServer().getPluginManager().isPluginEnabled("CoinsEngine")) {
         throw new EconomyLoadException("Could not find CoinsEngine");
      } else {
         this.registerCurrency();
      }
   }

   private void registerCurrency() throws EconomyLoadException {
      String currencyKey;
      if (this.currency != null && !this.currency.isEmpty()) {
         this.cur = CoinsEngineAPI.getCurrencyManager().getCurrency(this.currency);
         if (this.cur == null) {
            throw new EconomyLoadException("Failed to register a CoinsEngine currency named as '" + this.currency + "'");
         }

         currencyKey = this.currency;
         SendMessage.infoMessage("Successfully registered currency '" + this.currency + "' from CoinsEngine");
      } else {
         this.cur = (Currency)CoinsEngineAPI.getCurrencyManager().getCurrencies().stream().findFirst().orElse(null);
         if (this.cur == null) {
            throw new EconomyLoadException("Failed to find default currency from CoinsEngine");
         }

         currencyKey = this.cur.getName();
         SendMessage.infoMessage("Successfully hooked into CoinsEngine and using default currency: " + this.cur.getName());
      }

      String pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.excellent-economy:" + currencyKey);
      if (!ConfigManager.getConfig().contains(pathIgnoreCase)) {
         pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.excellent-economy");
      }

      this.formatSingular(pathIgnoreCase);
      this.formatPlural(pathIgnoreCase);
      this.formatFriendly(pathIgnoreCase);
      this.decimal = this.cur.isDecimal();
      this.priceFormat = PriceFormatter.getFormatter(pathIgnoreCase);
   }

   @Override
   public double getBalance(OfflinePlayer offlinePlayer) {
      return CoinsEngineAPI.getBalance((Player)offlinePlayer, this.cur);
   }

   @Override
   public void depositBalance(OfflinePlayer offlinePlayer, double balance) {
      CoinsUser coinsUser = (CoinsUser)CoinsEngineAPI.getUserManager().getUserData(offlinePlayer.getUniqueId());
      coinsUser.addBalance(this.cur, balance);
      CoinsEngineAPI.getUserManager().saveAsync(coinsUser);
   }

   @Override
   public boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance) {
      CoinsUser coinsUser = (CoinsUser)CoinsEngineAPI.getUserManager().getUserData(offlinePlayer.getUniqueId());
      coinsUser.removeBalance(this.cur, balance);
      CoinsEngineAPI.getUserManager().saveAsync(coinsUser);
      return true;
   }

   @Override
   public EcoType getType() {
      return new EcoType(EconomyType.EXCELLENT_ECONOMY, this.currency);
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
      return this.decimal;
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
      String currencyName = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".singular", this.cur.getSymbol()));
      String price = ChatUtil.formatColors(this.cur.getFormat().replace("%amount%", "%price%").replace("%currency_symbol%", currencyName));
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.singular = price.isEmpty() ? Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy() : price;
         } else {
            this.singular = price.isEmpty() ? Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy() : price;
         }
      } else {
         this.singular = price.isEmpty() ? Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", Lang.CURRENCYSYMBOL.get()).getLegacy() : price;
      }
   }

   private void formatPlural(String configPath) {
      String currencyName = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".plural", this.cur.getSymbol()));
      String price = ChatUtil.formatColors(this.cur.getFormat().replace("%amount%", "%price%").replace("%currency_symbol%", currencyName));
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.plural = price.isEmpty() ? Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy() : price;
         } else {
            this.plural = price.isEmpty() ? Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy() : price;
         }
      } else {
         this.plural = price.isEmpty() ? Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", Lang.CURRENCYSYMBOL.get()).getLegacy() : price;
      }
   }

   private void formatFriendly(String configPath) {
      this.friendly = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".friendly", this.cur.getName()));
   }

   private boolean isSymbol(String currencyName) {
      return currencyName.chars().count() == 1L;
   }
}
