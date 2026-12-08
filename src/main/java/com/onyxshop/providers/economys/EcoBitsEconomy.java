package com.onyxshop.providers.economys;

import com.willfp.ecobits.currencies.Currencies;
import com.willfp.ecobits.currencies.Currency;
import com.willfp.ecobits.currencies.CurrencyUtils;
import java.math.BigDecimal;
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

/**
 * Economy provider bridging the EcoBits plugin API.
 *
 * Wraps EcoBits currencies resolved by id or the first registered currency.
 * Currency strings come from {@code economy.currency-formats.ecobits[:currency]}.
 */
public class EcoBitsEconomy implements EconomyProvider {
   private String currency;
   private Currency cur;
   private String friendly;
   private String singular;
   private String plural;
   private boolean decimal;
   private boolean wait = false;
   private PriceFormatter.Format priceFormat;

   public EcoBitsEconomy(String currencyId) {
      this.currency = currencyId;
   }

   @Override
   public void setup(OnyxShop plugin) throws EconomyLoadException {
      if (plugin.getServer().getPluginManager().getPlugin("EcoBits") == null) {
         throw new EconomyLoadException("EcoBits is not installed");
      } else {
         if (Currencies.values().isEmpty()) {
            this.wait = true;
            plugin.runTaskLater(this::init, 20L);
         } else {
            this.init();
         }
      }
   }

   private void init() {
      if (this.wait && Currencies.values().isEmpty()) {
         this.wait = false;
         SendMessage.warnMessage("EcoBits still didn't finish loading, aborting without EcoBits... Please make sure it is up-to date.");
         OnyxShop.getInstance().getEcoHandler().mayContinue();
      } else {
         try {
            this.registerCurrency();
         } catch (EconomyLoadException exception) {
            SendMessage.warnMessage(exception.getMessage());
         }

         if (this.wait) {
            this.wait = false;
            OnyxShop.getInstance().getEcoHandler().mayContinue();
         }
      }
   }

   private void registerCurrency() throws EconomyLoadException {
      String currencyKey;
      if (this.currency != null && !this.currency.isEmpty()) {
         this.cur = Currencies.getByID(this.currency);
         if (this.cur == null) {
            throw new EconomyLoadException("Failed to register a EcoBits currency named as '" + this.currency + "'");
         }

         currencyKey = this.currency;
         SendMessage.infoMessage("Successfully registered currency '" + this.cur.getName() + "' from EcoBits");
      } else {
         this.cur = (Currency)Currencies.values().stream().findFirst().orElse(null);
         if (this.cur == null) {
            throw new EconomyLoadException("Failed to find default currency from EcoBits");
         }

         currencyKey = this.cur.getId();
         SendMessage.infoMessage("Successfully hooked into EcoBits and using default currency: " + currencyKey + "(" + this.cur.getName() + ")");
      }

      String pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.ecobits:" + currencyKey);
      if (!ConfigManager.getConfig().contains(pathIgnoreCase)) {
         pathIgnoreCase = ConfigManager.getPathIgnoreCase("economy.currency-formats.ecobits");
      }

      this.formatSingular(pathIgnoreCase);
      this.formatPlural(pathIgnoreCase);
      this.formatFriendly(pathIgnoreCase);
      this.decimal = this.cur.isDecimal();
      this.priceFormat = PriceFormatter.getFormatter(pathIgnoreCase);
   }

   @Override
   public double getBalance(OfflinePlayer offlinePlayer) {
      return CurrencyUtils.getBalance(offlinePlayer, this.cur).doubleValue();
   }

   @Override
   public void depositBalance(OfflinePlayer offlinePlayer, double balance) {
      CurrencyUtils.setBalance(offlinePlayer, this.cur, CurrencyUtils.getBalance(offlinePlayer, this.cur).add(new BigDecimal(balance)));
   }

   @Override
   public boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance) {
      CurrencyUtils.setBalance(offlinePlayer, this.cur, CurrencyUtils.getBalance(offlinePlayer, this.cur).subtract(new BigDecimal(balance)));
      return true;
   }

   @Override
   public EcoType getType() {
      return new EcoType(EconomyType.ECOBITS, this.currency);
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
      String currencyName = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".singular", this.cur.getName()));
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.singular = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy();
         } else {
            this.singular = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy();
         }
      } else {
         this.singular = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", Lang.CURRENCYSYMBOL.get()).getLegacy();
      }
   }

   private void formatPlural(String configPath) {
      String currencyName = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".plural", this.cur.getName()));
      if (!currencyName.isEmpty()) {
         if (this.isSymbol(currencyName)) {
            this.plural = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", currencyName).getLegacy();
         } else {
            this.plural = Lang.NAMED_PRICING_FORMAT.get().replace("%currency-format%", currencyName).getLegacy();
         }
      } else {
         this.plural = Lang.SYMBOL_PRICING_FORMAT.get().replace("%symbol%", Lang.CURRENCYSYMBOL.get()).getLegacy();
      }
   }

   private void formatFriendly(String configPath) {
      this.friendly = ChatUtil.formatColors(ConfigManager.getConfig().getString(configPath + ".friendly", this.cur.getName()));
   }

   private boolean isSymbol(String currencyName) {
      return currencyName.chars().count() == 1L;
   }
}
