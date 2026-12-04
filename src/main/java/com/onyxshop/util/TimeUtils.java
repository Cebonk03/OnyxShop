package com.onyxshop.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import com.onyxshop.files.Lang;

/**
 * Duration parsing/formatting helpers. Durations are expressed as space-separated
 * tokens such as {@code 1d 2h 30m}; each unit's suffix and translated name come
 * from the language file.
 */
public class TimeUtils {
   private static String[] timeFormats = new String[]{
      Lang.TIME_FORMAT_SECONDS.get().getLegacy(),
      Lang.TIME_FORMAT_MINUTES.get().getLegacy(),
      Lang.TIME_FORMAT_HOURS.get().getLegacy(),
      Lang.TIME_FORMAT_DAYS.get().getLegacy()
   };

   public TimeUtils() {
   }

   /**
    * Parses a duration string into milliseconds.
    *
    * @throws ParseException when a token has an unknown unit or a non-numeric value
    */
   public static long getTime(String duration) throws ParseException {
      long time = 0L;

      for (String token : duration.split(" ")) {
         TimeUtils.TimeUnit timeUnit = TimeUtils.TimeUnit.fromFormat(token.replaceAll("\\d", ""));
         if (timeUnit == null) {
            throw new ParseException("Invalid date object for '" + token.replaceAll("\\d", "") + "'", 1);
         }

         try {
            time += timeUnit.toMillis(Integer.parseInt(token.replaceAll("[a-zA-Z]", "")));
         } catch (NumberFormatException exception) {
            throw new ParseException("Could not parse the given date object", 1);
         }
      }

      return time;
   }

   /** Formats a millisecond duration using the largest applicable units. */
   public static String getReadableTime(long time) {
      StringBuilder builder = new StringBuilder();

      for (TimeUtils.TimeUnit timeUnit : TimeUtils.TimeUnit.VALUES) {
         long unitCount = time / timeUnit.millis;
         if (unitCount != 0L) {
            if (!builder.toString().isEmpty()) {
               builder.append(" ");
            }

            builder.append(unitCount).append(timeUnit.translated);
            time -= unitCount * timeUnit.millis;
         }
      }

      return builder.toString();
   }

   private static String parseTime(long... values) {
      StringBuilder builder = new StringBuilder();

      for (int time = values.length - 1; time > -1; time--) {
         builder.append(values[time]).append(timeFormats[time]);
         if (time != 0) {
            builder.append(" ");
         }
      }

      return builder.toString();
   }

   public static String getDate(long timestamp) {
      SimpleDateFormat simpleDateFormat = new SimpleDateFormat("E, dd MMM yyyy");
      return simpleDateFormat.format(timestamp);
   }

   public static String getDateTime(long timestamp) {
      SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
      return simpleDateFormat.format(timestamp);
   }

   /** Duration units with their millisecond factor and display suffix. */
   private static enum TimeUnit {
      SECONDS(1000L, "s", Lang.TIME_FORMAT_SECONDS.get().getLegacy()),
      MINUTES(SECONDS.toMillis(60L), "m", Lang.TIME_FORMAT_MINUTES.get().getLegacy()),
      HOURS(MINUTES.toMillis(60L), "h", Lang.TIME_FORMAT_HOURS.get().getLegacy()),
      DAYS(HOURS.toMillis(24L), "d", Lang.TIME_FORMAT_DAYS.get().getLegacy()),
      WEEKS(DAYS.toMillis(7L), "w", "w"),
      MONTHS(DAYS.toMillis(30L), "mo", "mo");

      private final long millis;
      public final String format;
      public final String translated;
      public static final TimeUtils.TimeUnit[] VALUES = new TimeUtils.TimeUnit[]{MONTHS, WEEKS, DAYS, HOURS, MINUTES, SECONDS};

      private TimeUnit(long millis, String format, String translated) {
         this.millis = millis;
         this.format = format;
         this.translated = translated;
      }

      public static TimeUtils.TimeUnit fromFormat(String formatText) {
         for (TimeUtils.TimeUnit timeUnit : VALUES) {
            if (timeUnit.format.equals(formatText)) {
               return timeUnit;
            }
         }

         return null;
      }

      public long toMillis(long time) {
         return this.millis * time;
      }
   }
}
