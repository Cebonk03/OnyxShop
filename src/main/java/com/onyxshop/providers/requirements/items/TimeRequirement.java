package com.onyxshop.providers.requirements.items;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.providers.RequirementManager;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;
import org.bukkit.entity.Player;

/**
 * Requires the world time to fall inside an in-game time range, expressed as {@code HH:MM-HH:MM}.
 */
public class TimeRequirement implements com.onyxshop.providers.requirements.ItemRequirement {
   private final TimeRequirement.TimeRange range;
   private final RequirementManager.RequirementLore lore;

   public TimeRequirement(String timeRangeSpec, List<String> loreLines) throws ItemRequirementLoadException {
      String[] rangeParts = timeRangeSpec.split("-");

      try {
         this.range = new TimeRequirement.TimeRange(rangeParts[0], rangeParts[1]);
      } catch (ArrayIndexOutOfBoundsException exception) {
         throw new ItemRequirementLoadException("Invalid time range for " + timeRangeSpec + ", should be formatted as 00:00-00:00");
      }

      this.lore = RequirementManager.getLore(loreLines, Lang.TIME_REQUIREMENT_LORE.get().toString(), this.range.getMin(), this.range.getMax());
   }

   @Override
   public boolean isMet(Player player) {
      return this.range.isInRange(player.getWorld().getTime());
   }

   @Override
   public String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore) {
      return this.lore.get(player, useFastLore, forcePlainLore, "%progress%", this.range.format12(player.getWorld().getTime()));
   }

   @Override
   public void sendNotMetMessage(Player player) {
      SendMessage.chatToPlayer(
         player,
         Lang.TIME_REQUIREMENT_NOT_MET
            .get(player)
            .replace("%minTime%", this.range.getMin())
            .replace("%maxTime%", this.range.getMax())
            .replace("%progress%", this.range.format12(player.getWorld().getTime()))
      );
   }

   /**
    * Half-open daily tick range; wraps around midnight when {@code min > max}.
    */
   private class TimeRange {
      private final int ticksAtMidnight = 18000;
      private final int ticksPerDay = 24000;
      private final int ticksPerHour = 1000;
      private final double ticksPerMinute = 16.666666666666668;
      private final double ticksPerSecond = 0.2777777777777778;
      private final SimpleDateFormat SDFTwentyFour = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
      private final SimpleDateFormat SDFTwelve = new SimpleDateFormat("h:mm aa", Locale.ENGLISH);
      private final long min;
      private final long max;

      public TimeRange(String minSpec, String maxSpec) throws ItemRequirementLoadException {
         this.min = this.parse24(minSpec);
         this.max = this.parse24(maxSpec);
      }

      public boolean isInRange(long ticks) {
         return this.min > this.max ? ticks >= this.min || ticks <= this.max : ticks >= this.min && ticks <= this.max;
      }

      public String getMin() {
         return this.format12(this.min);
      }

      public String getMax() {
         return this.format12(this.max);
      }

      private long parse24(String timestamp) throws ItemRequirementLoadException {
         if (timestamp.length() == 5 && timestamp.contains(":")) {
            timestamp = timestamp.replace(":", "");
            if (!timestamp.matches("^[0-9]{2}[^0-9]?[0-9]{2}$")) {
               throw new ItemRequirementLoadException("Invalud timestamp for " + timestamp + ", can only contain numbers");
            } else {
               timestamp = timestamp.toLowerCase(Locale.ENGLISH).replaceAll("[^0-9]", "");
               int hours = Integer.parseInt(timestamp.substring(0, 2));
               if (hours <= 24 && hours >= 0) {
                  int minutes = Integer.parseInt(timestamp.substring(2, 4));
                  if (minutes <= 60 && minutes >= 0) {
                     return this.hoursMinutesToTicks(hours, minutes);
                  } else {
                     throw new ItemRequirementLoadException("Invalid amount of minutes for timestamp " + timestamp + " should be in range of 0-60");
                  }
               } else {
                  throw new ItemRequirementLoadException("Invalid amount of hours for timestamp " + timestamp + " should be in range of 0-24");
               }
            }
         } else {
            throw new ItemRequirementLoadException("Invalid timestamp for " + timestamp + ", should be formatted as 00:00");
         }
      }

      private long hoursMinutesToTicks(int hours, int minutes) {
         long totalTicks = 18000L;
         totalTicks += hours * 1000;
         totalTicks = (long)(totalTicks + minutes / 60.0 * 1000.0);
         return totalTicks % 24000L;
      }

      public String format24(long ticks) {
         synchronized (this.SDFTwentyFour) {
            return this.formatDateFormat(ticks, this.SDFTwentyFour);
         }
      }

      public String format12(long ticks) {
         synchronized (this.SDFTwelve) {
            return this.formatDateFormat(ticks, this.SDFTwelve);
         }
      }

      private String formatDateFormat(long ticks, SimpleDateFormat dateFormat) {
         Date date = this.ticksToDate(ticks);
         return dateFormat.format(date);
      }

      private Date ticksToDate(long ticks) {
         ticks = ticks - 18000L + 24000L;
         long days = ticks / 24000L;
         ticks -= days * 24000L;
         long hours = ticks / 1000L;
         ticks -= hours * 1000L;
         long minutes = (long)Math.floor(ticks / 16.666666666666668);
         double fractionalTicks = ticks - minutes * 16.666666666666668;
         long seconds = (long)Math.floor(fractionalTicks / 0.2777777777777778);
         Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("GMT"), Locale.ENGLISH);
         calendar.setLenient(true);
         calendar.set(0, 0, 1, 0, 0, 0);
         calendar.add(6, (int)days);
         calendar.add(11, (int)hours);
         calendar.add(12, (int)minutes);
         calendar.add(13, (int)seconds + 1);
         return calendar.getTime();
      }
   }
}
