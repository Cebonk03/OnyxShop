package com.onyxshop.util.cron;

import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.TimeZone;

/**
 * Quartz-compatible cron parser and evaluator, replacing the shaded Quartz scheduler. Supported
 * fields are {@code second minute hour day-of-month month day-of-week [year]}; a five field
 * expression keeps the classic {@code minute hour day-of-month month day-of-week} layout and pins
 * seconds to {@code 0}. Day-of-week numbers follow Quartz ({@code 1 = SUN} ... {@code 7 = SAT}) and
 * the {@code L}, {@code W}, {@code #} and {@code L-nW} day modifiers are supported.
 */
public final class CronExpression {
   private static final String[] MONTH_NAMES = {
      "JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
   };
   private static final String[] DAY_NAMES = { "SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT" };
   private static final String SECOND_FIELD = "second";
   private static final String MINUTE_FIELD = "minute";
   private static final String HOUR_FIELD = "hour";
   private static final String DAY_OF_MONTH_FIELD = "day-of-month";
   private static final String MONTH_FIELD = "month";
   private static final String DAY_OF_WEEK_FIELD = "day-of-week";
   private static final String YEAR_FIELD = "year";
   private static final int MIN_YEAR = 1970;
   private static final int MAX_YEAR = 2199;
   private static final int MAX_ITERATIONS = 100000;

   private final String expression;
   private final ZoneId zone;
   private final boolean[] seconds = new boolean[60];
   private final boolean[] minutes = new boolean[60];
   private final boolean[] hours = new boolean[24];
   private final boolean[] daysOfMonth = new boolean[32];
   private final boolean[] months = new boolean[13];
   private final boolean[] daysOfWeek = new boolean[8];
   private final boolean[] years = new boolean[MAX_YEAR + 1];
   private boolean dayOfMonthRestricted;
   private boolean dayOfWeekRestricted;
   /** {@code -1} when unused, {@code 0} for {@code L}, {@code n} for {@code L-n}. */
   private int lastDayOffset = -1;
   /** Whether the last-day target ({@code LW} or {@code L-nW}) snaps to the nearest weekday. */
   private boolean lastDayNearestWeekday;
   /** {@code -1} when unused, otherwise the {@code n} of {@code nW}. */
   private int nearestWeekday = -1;
   /** {@code -1} when unused, otherwise the weekday of {@code dL}. */
   private int lastDayOfWeek = -1;
   /** {@code -1} when unused, otherwise the {@code k} of {@code d#k}. */
   private int nthDayOfWeek = -1;
   private int nthWeekday;

   private CronExpression(String expression, ZoneId zone, String[] fields) throws ParseException {
      this.expression = expression;
      this.zone = zone;
      int offset = fields.length == 5 ? 0 : 1;
      this.parseValues(fields.length == 5 ? "0" : fields[0], SECOND_FIELD, this.seconds, 0, 59, null);
      this.parseValues(fields[offset], MINUTE_FIELD, this.minutes, 0, 59, null);
      this.parseValues(fields[offset + 1], HOUR_FIELD, this.hours, 0, 23, null);
      this.parseDayOfMonth(fields[offset + 2]);
      this.parseValues(fields[offset + 3], MONTH_FIELD, this.months, 1, 12, MONTH_NAMES);
      this.parseDayOfWeek(fields[offset + 4]);
      if (fields.length == 7) {
         this.parseValues(fields[6], YEAR_FIELD, this.years, MIN_YEAR, MAX_YEAR, null);
      } else {
         this.fillRange(this.years, MIN_YEAR, MAX_YEAR, 1);
      }
   }

   /** Copies the parsed fields, replacing only the zone. */
   private CronExpression(CronExpression source, ZoneId zone) {
      this.expression = source.expression;
      this.zone = zone;
      System.arraycopy(source.seconds, 0, this.seconds, 0, source.seconds.length);
      System.arraycopy(source.minutes, 0, this.minutes, 0, source.minutes.length);
      System.arraycopy(source.hours, 0, this.hours, 0, source.hours.length);
      System.arraycopy(source.daysOfMonth, 0, this.daysOfMonth, 0, source.daysOfMonth.length);
      System.arraycopy(source.months, 0, this.months, 0, source.months.length);
      System.arraycopy(source.daysOfWeek, 0, this.daysOfWeek, 0, source.daysOfWeek.length);
      System.arraycopy(source.years, 0, this.years, 0, source.years.length);
      this.dayOfMonthRestricted = source.dayOfMonthRestricted;
      this.dayOfWeekRestricted = source.dayOfWeekRestricted;
      this.lastDayOffset = source.lastDayOffset;
      this.lastDayNearestWeekday = source.lastDayNearestWeekday;
      this.nearestWeekday = source.nearestWeekday;
      this.lastDayOfWeek = source.lastDayOfWeek;
      this.nthDayOfWeek = source.nthDayOfWeek;
      this.nthWeekday = source.nthWeekday;
   }

   /** Parses a cron expression in UTC; use {@link #inTimeZone(TimeZone)} for another zone. */
   public static CronExpression parse(String expression) throws ParseException {
      if (expression == null) {
         throw new ParseException("Cron expression must not be null", 0);
      }

      String trimmed = expression.trim();
      if (trimmed.isEmpty()) {
         throw new ParseException("Cron expression must not be empty", 0);
      }

      String[] fields = trimmed.split("\\s+");
      if (fields.length < 5 || fields.length > 7) {
         throw new ParseException("Invalid cron expression '" + trimmed + "': expected 5, 6 or 7 fields but found " + fields.length, 0);
      }

      return new CronExpression(trimmed, ZoneId.of("UTC"), fields);
   }

   /** Returns a copy of this expression evaluated in the given zone. */
   public CronExpression inTimeZone(TimeZone timeZone) {
      ZoneId zoneId = timeZone == null ? ZoneId.of("UTC") : timeZone.toZoneId();
      return new CronExpression(this, zoneId);
   }

   public String getCronExpression() {
      return this.expression;
   }

   /**
    * Returns the first fire time strictly after {@code epochMillis} (epoch millis), or {@code -1}
    * when the expression never fires again within the supported year range.
    */
   public long nextAfter(long epochMillis) {
      LocalDateTime candidate = Instant.ofEpochMilli(epochMillis).atZone(this.zone).toLocalDateTime().plusSeconds(1).withNano(0);
      for (int iteration = 0; iteration < MAX_ITERATIONS; iteration++) {
         int year = candidate.getYear();
         if (year > MAX_YEAR) {
            return -1L;
         }

         if (year < MIN_YEAR) {
            candidate = LocalDateTime.of(MIN_YEAR, 1, 1, 0, 0, 0);
            continue;
         }

         if (!this.years[year]) {
            int nextYear = this.nextAllowed(this.years, year + 1, MAX_YEAR);
            if (nextYear < 0) {
               return -1L;
            }

            candidate = LocalDateTime.of(nextYear, 1, 1, 0, 0, 0);
            continue;
         }

         int month = candidate.getMonthValue();
         if (!this.months[month]) {
            int nextMonth = this.nextAllowed(this.months, month + 1, 12);
            if (nextMonth < 0) {
               candidate = LocalDateTime.of(year + 1, 1, 1, 0, 0, 0);
            } else {
               candidate = LocalDateTime.of(year, nextMonth, 1, 0, 0, 0);
            }

            continue;
         }

         if (!this.dayMatches(year, month, candidate.getDayOfMonth())) {
            candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), 0, 0, 0).plusDays(1);
            continue;
         }

         int hour = candidate.getHour();
         if (!this.hours[hour]) {
            int nextHour = this.nextAllowed(this.hours, hour + 1, 23);
            if (nextHour < 0) {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), 0, 0, 0).plusDays(1);
            } else {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), nextHour, 0, 0);
            }

            continue;
         }

         int minute = candidate.getMinute();
         if (!this.minutes[minute]) {
            int nextMinute = this.nextAllowed(this.minutes, minute + 1, 59);
            if (nextMinute < 0) {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), hour, 0, 0).plusHours(1);
            } else {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), hour, nextMinute, 0);
            }

            continue;
         }

         int second = candidate.getSecond();
         if (!this.seconds[second]) {
            int nextSecond = this.nextAllowed(this.seconds, second + 1, 59);
            if (nextSecond < 0) {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), hour, minute, 0).plusMinutes(1);
            } else {
               candidate = LocalDateTime.of(year, month, candidate.getDayOfMonth(), hour, minute, nextSecond);
            }

            continue;
         }

         long fireTime = this.toEpochMillis(candidate);
         if (fireTime <= epochMillis) {
            // Either a local time inside a DST gap that the zone shifted forward, or an ambiguous
            // fall-back time resolved to the earlier offset: skip ahead and retry.
            candidate = candidate.plusSeconds(1);
            continue;
         }

         return fireTime;
      }

      return -1L;
   }

   /** Converts a local time to epoch millis; a DST gap yields {@code -1} so the caller skips it. */
   private long toEpochMillis(LocalDateTime local) {
      ZonedDateTime zoned = ZonedDateTime.of(local, this.zone);
      if (!zoned.toLocalDateTime().equals(local)) {
         return -1L;
      }

      return zoned.toInstant().toEpochMilli();
   }

   private int nextAllowed(boolean[] values, int from, int to) {
      for (int index = from; index <= to; index++) {
         if (values[index]) {
            return index;
         }
      }

      return -1;
   }

   private boolean dayMatches(int year, int month, int dayOfMonth) {
      if (!this.dayOfMonthRestricted && !this.dayOfWeekRestricted) {
         return true;
      }

      boolean dayOfMonthMatch = this.dayOfMonthRestricted && this.dayOfMonthMatches(year, month, dayOfMonth);
      boolean dayOfWeekMatch = this.dayOfWeekRestricted && this.dayOfWeekMatches(year, month, dayOfMonth);
      if (this.dayOfMonthRestricted && this.dayOfWeekRestricted) {
         return dayOfMonthMatch || dayOfWeekMatch;
      }

      return this.dayOfMonthRestricted ? dayOfMonthMatch : dayOfWeekMatch;
   }

   private boolean dayOfMonthMatches(int year, int month, int dayOfMonth) {
      if (this.daysOfMonth[dayOfMonth]) {
         return true;
      }

      int lastDay = LocalDate.of(year, month, 1).lengthOfMonth();
      int lastTargetDay = lastDay - this.lastDayOffset;
      if (this.lastDayOffset >= 0 && lastTargetDay >= 1) {
         if (!this.lastDayNearestWeekday) {
            if (dayOfMonth == lastTargetDay) {
               return true;
            }
         } else {
            LocalDate target = LocalDate.of(year, month, lastTargetDay);
            int weekDay = target.getDayOfWeek().getValue();
            if (weekDay == 6) {
               target = target.getDayOfMonth() > 1 ? target.minusDays(1) : target.plusDays(2);
            } else if (weekDay == 7) {
               target = target.getDayOfMonth() + 1 <= lastDay ? target.plusDays(1) : target.minusDays(2);
            }

            if (dayOfMonth == target.getDayOfMonth()) {
               return true;
            }
         }
      }

      return this.nearestWeekday > 0 && dayOfMonth == this.nearestWeekdayIn(year, month);
   }

   private int nearestWeekdayIn(int year, int month) {
      int lastDay = LocalDate.of(year, month, 1).lengthOfMonth();
      LocalDate target = LocalDate.of(year, month, Math.min(this.nearestWeekday, lastDay));
      int weekDay = target.getDayOfWeek().getValue();
      if (weekDay == 6) {
         target = target.getDayOfMonth() > 1 ? target.minusDays(1) : target.plusDays(2);
      } else if (weekDay == 7) {
         target = target.getDayOfMonth() + 1 <= lastDay ? target.plusDays(1) : target.minusDays(2);
      }

      return target.getDayOfMonth();
   }

   private boolean dayOfWeekMatches(int year, int month, int dayOfMonth) {
      int quartzDayOfWeek = quartzDayOfWeek(LocalDate.of(year, month, dayOfMonth));
      if (this.daysOfWeek[quartzDayOfWeek]) {
         return true;
      }

      if (this.lastDayOfWeek == quartzDayOfWeek) {
         return dayOfMonth + 7 > LocalDate.of(year, month, 1).lengthOfMonth();
      }

      if (this.nthDayOfWeek > 0 && this.nthWeekday == quartzDayOfWeek) {
         int occurrence = (dayOfMonth - 1) / 7 + 1;
         return occurrence == this.nthDayOfWeek;
      }

      return false;
   }

   private static int quartzDayOfWeek(LocalDate date) {
      // java.time: 1 = MON ... 7 = SUN; Quartz: 1 = SUN ... 7 = SAT.
      return date.getDayOfWeek().getValue() % 7 + 1;
   }

   private void parseDayOfMonth(String token) throws ParseException {
      if ("*".equals(token) || "?".equals(token)) {
         this.fillRange(this.daysOfMonth, 1, 31, 1);
         this.dayOfMonthRestricted = false;
         return;
      }

      this.dayOfMonthRestricted = true;
      String[] parts = token.split(",", -1);
      for (String part : parts) {
         String upper = part.toUpperCase();
         if ("L".equals(upper) || "LW".equals(upper) || upper.startsWith("L-")) {
            if (this.lastDayOffset >= 0) {
               throw new ParseException("Support for specifying multiple last days is not implemented: '" + token + "'", 0);
            }

            if ("L".equals(upper)) {
               this.lastDayOffset = 0;
            } else if ("LW".equals(upper)) {
               this.lastDayOffset = 0;
               this.lastDayNearestWeekday = true;
            } else {
               int offset;
               if (upper.endsWith("W")) {
                  offset = this.parseIntToken(part.substring(2, part.length() - 1), DAY_OF_MONTH_FIELD);
                  this.lastDayNearestWeekday = true;
               } else {
                  offset = this.parseIntToken(part.substring(2), DAY_OF_MONTH_FIELD);
               }

               if (offset < 0 || offset > 30) {
                  throw new ParseException("Invalid value '" + part + "' in " + DAY_OF_MONTH_FIELD + " field: must be between L-0 and L-30", 0);
               }

               this.lastDayOffset = offset;
            }
         } else if (upper.length() > 1 && upper.endsWith("W")) {
            if (this.nearestWeekday > 0) {
               throw new ParseException("Support for specifying multiple nearest weekdays is not implemented: '" + token + "'", 0);
            }

            this.nearestWeekday = this.resolveValue(part.substring(0, part.length() - 1), null, 1, DAY_OF_MONTH_FIELD);
         } else {
            this.parseValues(part, DAY_OF_MONTH_FIELD, this.daysOfMonth, 1, 31, null);
         }
      }
   }

   private void parseDayOfWeek(String token) throws ParseException {
      if ("*".equals(token) || "?".equals(token)) {
         this.fillRange(this.daysOfWeek, 1, 7, 1);
         this.dayOfWeekRestricted = false;
         return;
      }

      this.dayOfWeekRestricted = true;
      String[] parts = token.split(",", -1);
      for (String part : parts) {
         String upper = part.toUpperCase();
         if ("L".equals(upper)) {
            this.daysOfWeek[7] = true;
         } else if (upper.length() > 1 && upper.endsWith("L")) {
            if (this.lastDayOfWeek >= 0) {
               throw new ParseException("Support for specifying multiple last days is not implemented: '" + token + "'", 0);
            }

            this.lastDayOfWeek = this.resolveValue(part.substring(0, part.length() - 1), DAY_NAMES, 1, DAY_OF_WEEK_FIELD);
         } else if (upper.indexOf('#') >= 0) {
            if (this.nthDayOfWeek > 0) {
               throw new ParseException("Support for specifying multiple \"nth\" days is not implemented: '" + token + "'", 0);
            }

            int hash = upper.indexOf('#');
            this.nthWeekday = this.resolveValue(part.substring(0, hash), DAY_NAMES, 1, DAY_OF_WEEK_FIELD);
            this.nthDayOfWeek = this.parseIntToken(part.substring(hash + 1), DAY_OF_WEEK_FIELD);
            if (this.nthDayOfWeek < 1 || this.nthDayOfWeek > 5) {
               throw new ParseException("Invalid value '" + part + "' in " + DAY_OF_WEEK_FIELD + " field: the # occurrence must be between 1 and 5", 0);
            }
         } else {
            this.parseValues(part, DAY_OF_WEEK_FIELD, this.daysOfWeek, 1, 7, DAY_NAMES);
         }
      }
   }

   private void parseValues(String token, String fieldName, boolean[] values, int min, int max, String[] names) throws ParseException {
      if ("*".equals(token)) {
         this.fillRange(values, min, max, 1);
         return;
      }

      String[] parts = token.split(",", -1);
      for (String part : parts) {
         if (part.isEmpty()) {
            throw new ParseException("Invalid value '' in " + fieldName + " field", 0);
         }

         String base = part;
         int step = 1;
         int slash = part.indexOf('/');
         if (slash >= 0) {
            base = part.substring(0, slash);
            step = this.parseIntToken(part.substring(slash + 1), fieldName);
            if (step <= 0) {
               throw new ParseException("Invalid step '" + part + "' in " + fieldName + " field: must be greater than 0", 0);
            }
         }

         int from;
         int to;
         if ("*".equals(base)) {
            from = min;
            to = max;
         } else if (base.indexOf('-') > 0) {
            int dash = base.indexOf('-');
            from = this.resolveValue(base.substring(0, dash), names, min, fieldName);
            to = this.resolveValue(base.substring(dash + 1), names, min, fieldName);
         } else {
            from = this.resolveValue(base, names, min, fieldName);
            to = slash >= 0 ? max : from;
         }

         if (from > to) {
            throw new ParseException("Invalid range '" + part + "' in " + fieldName + " field: start must not be greater than end", 0);
         }

         this.fillRange(values, from, to, step);
      }
   }

   private void fillRange(boolean[] values, int from, int to, int step) {
      for (int index = from; index <= to; index += step) {
         values[index] = true;
      }
   }

   private int resolveValue(String token, String[] names, int min, String fieldName) throws ParseException {
      if (names != null) {
         for (int index = 0; index < names.length; index++) {
            if (names[index].equalsIgnoreCase(token)) {
               return min + index;
            }
         }
      }

      int value = this.parseIntToken(token, fieldName);
      int max = fieldName.equals(SECOND_FIELD) || fieldName.equals(MINUTE_FIELD)
         ? 59
         : fieldName.equals(HOUR_FIELD) ? 23 : fieldName.equals(DAY_OF_MONTH_FIELD) ? 31 : fieldName.equals(MONTH_FIELD) ? 12 : fieldName.equals(DAY_OF_WEEK_FIELD) ? 7 : MAX_YEAR;
      if (value < min || value > max) {
         throw new ParseException("Invalid value '" + value + "' in " + fieldName + " field: must be between " + min + " and " + max, 0);
      }

      return value;
   }

   private int parseIntToken(String token, String fieldName) throws ParseException {
      if (token.isEmpty()) {
         throw new ParseException("Invalid value '' in " + fieldName + " field", 0);
      }

      try {
         return Integer.parseInt(token.trim());
      } catch (NumberFormatException exception) {
         throw new ParseException("Invalid value '" + token + "' in " + fieldName + " field", 0);
      }
   }
}
