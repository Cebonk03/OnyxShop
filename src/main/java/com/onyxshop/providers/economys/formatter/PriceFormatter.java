package com.onyxshop.providers.economys.formatter;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.EconomyProvider;
import com.onyxshop.util.EconomyHandler;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

/**
 * Factory for price formatters that render currency amounts for display.
 *
 * Each formatter is configured from the {@code economy.currency-formats} config section
 * (optionally per section id) and falls back to the global format settings. Format
 * instances wrap a mutable {@link NumberFormat} and are not thread-safe.
 */
public class PriceFormatter {
   public PriceFormatter() {
   }

   /** Returns a formatter for the global currency format settings. */
   public static PriceFormatter.Format getFormatter() {
      Locale locale = Locale.forLanguageTag(ConfigManager.getConfig().getString("language.locale", "en-US"));
      NumberFormat numberFormat = getCurrencyFormat(locale, ConfigManager.getConfig().getString("language.currency-format", "#,##0.00"), "language.currency-format");
      List<String> magnitudes = getMagnitudes((String)null);
      return (PriceFormatter.Format)(magnitudes.isEmpty()
         ? new PriceFormatter.LongFormat(locale, numberFormat)
         : new PriceFormatter.ShortFormat(locale, numberFormat, magnitudes.toArray(new String[0])));
   }

   /**
    * Returns a formatter for the given config section id, falling back to the
    * default formatter when the section defines no format, locale, or
    * abbreviations.
    */
   public static PriceFormatter.Format getFormatter(String sectionId) {
      if (!ConfigManager.getConfig().contains(sectionId + ".format")
         && !ConfigManager.getConfig().contains(sectionId + ".locale")
         && !ConfigManager.getConfig().contains(sectionId + ".abbreviations")) {
         return EconomyHandler.getDefaultFormatter();
      } else {
         Locale locale = Locale.forLanguageTag(getLocale(sectionId));
         NumberFormat numberFormat = getCurrencyFormat(locale, getFormat(sectionId), sectionId + ".format");
         List<String> magnitudes = getMagnitudes(sectionId);
         return (PriceFormatter.Format)(magnitudes.isEmpty()
            ? new PriceFormatter.LongFormat(locale, numberFormat)
            : new PriceFormatter.ShortFormat(locale, numberFormat, magnitudes.toArray(new String[0])));
      }
   }

   private static String getFormat(String sectionId) {
      String defaultFormat = ConfigManager.getConfig().getString("language.currency-format", "#,##0.00");
      return ConfigManager.getConfig().getString(sectionId + ".format", defaultFormat);
   }

   private static String getLocale(String sectionId) {
      String defaultLocale = ConfigManager.getConfig().getString("language.locale", "en-US");
      return ConfigManager.getConfig().getString(sectionId + ".locale", defaultLocale);
   }

   private static List<String> getMagnitudes(@Nullable String sectionId) {
      if (sectionId == null || !ConfigManager.getConfig().contains(sectionId + ".abbreviations.enabled")) {
         return (List<String>)(ConfigManager.getConfig().getBoolean("language.abbreviations.enabled")
            ? ConfigManager.getConfig().getStringList("language.abbreviations.formats")
            : new ArrayList<>());
      } else {
         return (List<String>)(ConfigManager.getConfig().getBoolean(sectionId + ".abbreviations.enabled")
            ? ConfigManager.getConfig().getStringList(sectionId + ".abbreviations.formats")
            : new ArrayList<>());
      }
   }

   private static List<String> getMagnitudes(ConfigurationSection section) {
      ArrayList magnitudes = new ArrayList();

      for (String key : section.getKeys(false)) {
         magnitudes.add(section.getString(key));
      }

      return magnitudes;
   }

   private static NumberFormat getCurrencyFormat(Locale locale, String pattern, String configPath) {
      DecimalFormat decimalFormat;
      try {
         decimalFormat = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale));
      } catch (IllegalArgumentException exception) {
         SendMessage.warnMessage("Could not load currency format of '" + pattern + "' at " + configPath + ", with reason: " + exception.getMessage());
         decimalFormat = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(locale));
      }

      decimalFormat.setRoundingMode(RoundingMode.FLOOR);
      return decimalFormat;
   }

   /** Strategy that renders a currency amount and rounds values before storage. */
   public interface Format {
      String format(EconomyProvider economy, double amount);

      double round(double amount);
   }

   /** Plain formatter that uses the configured number pattern with no abbreviation. */
   public static final class LongFormat implements PriceFormatter.Format {
      private final int decimalPoints;
      private final Locale locale;
      private final NumberFormat format;

      public LongFormat(Locale locale, NumberFormat numberFormat) {
         this.locale = locale;
         this.format = numberFormat;
         this.decimalPoints = numberFormat.getMaximumFractionDigits();
      }

      @Override
      public String format(EconomyProvider economy, double amount) {
         return !economy.isDecimal()
            ? (amount == 1.0 ? economy.getSingular() : economy.getPlural()).replace("%price%", String.format(this.locale, "%,.0f", (double)Math.round(amount)))
            : (amount == 1.0 ? economy.getSingular() : economy.getPlural()).replace("%price%", this.format.format(amount));
      }

      @Override
      public double round(double amount) {
         long scale = (long)Math.pow(10.0, this.decimalPoints);
         amount *= scale;
         long roundedAmount = Math.round(amount);
         return (double)roundedAmount / scale;
      }
   }

   /**
    * Formatter that abbreviates large amounts using magnitude suffixes (for
    * example {@code 1.5k}) and falls back to the plain pattern below the threshold.
    */
   public static final class ShortFormat implements PriceFormatter.Format {
      private final int decimalPoints;
      private final Locale locale;
      private final NumberFormat format;
      private final String[] magnitudes;

      public ShortFormat(Locale locale, NumberFormat numberFormat, String[] magnitudeSuffixes) {
         this.locale = locale;
         this.format = numberFormat;
         this.magnitudes = magnitudeSuffixes;
         this.decimalPoints = numberFormat.getMaximumFractionDigits();
      }

      @Override
      public String format(EconomyProvider economy, double amount) {
         if (amount >= 1000.0) {
            return economy.getPlural().replace("%price%", this.formatShort(amount));
         } else {
            return !economy.isDecimal()
               ? (amount == 1.0 ? economy.getSingular() : economy.getPlural()).replace("%price%", String.format(this.locale, "%,.0f", (double)Math.round(amount)))
               : (amount == 1.0 ? economy.getSingular() : economy.getPlural()).replace("%price%", this.format.format(amount));
         }
      }

      @Override
      public double round(double amount) {
         long scale = (long)Math.pow(10.0, this.decimalPoints);
         amount *= scale;
         long roundedAmount = Math.round(amount);
         return (double)roundedAmount / scale;
      }

      private String formatShort(double amount) {
         int magnitudeIndex = 0;

         while (true) {
            amount /= 1000.0;
            if (amount < 1000.0) {
               return amount == (int)amount ? (int)amount + this.magnitudes[magnitudeIndex] : String.format(this.locale, "%,.1f", amount) + this.magnitudes[magnitudeIndex];
            }

            magnitudeIndex++;
         }
      }
   }
}
