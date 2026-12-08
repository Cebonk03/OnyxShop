package com.onyxshop.util.cron;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.text.ParseException;
import java.time.Instant;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

class CronExpressionTest {
   private static long iso(String instant) {
      return Instant.parse(instant).toEpochMilli();
   }

   private static String next(String expression, String from) throws ParseException {
      return Instant.ofEpochMilli(CronExpression.parse(expression).nextAfter(iso(from))).toString();
   }

   @Test
   void stepsSeconds() throws ParseException {
      assertEquals("2026-01-01T00:00:10Z", next("*/10 * * * * ?", "2026-01-01T00:00:00Z"));
   }

   @Test
   void fiveFieldPinsSeconds() throws ParseException {
      assertEquals("2026-01-01T00:05:00Z", next("*/5 * * * *", "2026-01-01T00:00:00Z"));
   }

   @Test
   void weeklyAtNoon() throws ParseException {
      assertEquals("2026-01-05T12:00:00Z", next("0 0 12 ? * MON", "2026-01-01T00:00:00Z"));
   }

   @Test
   void lastDayOfMonth() throws ParseException {
      assertEquals("2026-02-28T09:30:00Z", next("0 30 9 L * ?", "2026-02-01T00:00:00Z"));
   }

   @Test
   void lastWeekdayOfMonth() throws ParseException {
      assertEquals("2026-05-29T09:00:00Z", next("0 0 9 LW * ?", "2026-05-01T00:00:00Z"));
   }

   @Test
   void nearestWeekday() throws ParseException {
      assertEquals("2026-08-14T09:00:00Z", next("0 0 9 15W * ?", "2026-08-01T00:00:00Z"));
   }

   @Test
   void nthWeekdayOfMonth() throws ParseException {
      assertEquals("2026-01-12T09:00:00Z", next("0 0 9 ? * MON#2", "2026-01-01T00:00:00Z"));
   }

   @Test
   void lastWeekdayOfWeek() throws ParseException {
      assertEquals("2026-01-30T09:00:00Z", next("0 0 9 ? * FRIL", "2026-01-01T00:00:00Z"));
   }

   @Test
   void bareLastDayOfWeekMeansSaturday() throws ParseException {
      assertEquals("2026-01-03T12:00:00Z", next("0 0 12 ? * L", "2026-01-01T00:00:00Z"));
   }

   @Test
   void lastDayOffset() throws ParseException {
      assertEquals("2026-06-27T09:00:00Z", next("0 0 9 L-3 * ?", "2026-06-01T00:00:00Z"));
   }

   @Test
   void lastDayOffsetNearestWeekday() throws ParseException {
      assertEquals("2026-06-26T09:00:00Z", next("0 0 9 L-3W * ?", "2026-06-01T00:00:00Z"));
   }

   @Test
   void rejectsMultipleNthDays() {
      assertThrows(ParseException.class, () -> CronExpression.parse("0 0 9 ? * MON#1,FRI#3"));
   }

   @Test
   void rejectsMultipleNearestWeekdays() {
      assertThrows(ParseException.class, () -> CronExpression.parse("0 0 9 15W,20W * ?"));
   }

   @Test
   void rejectsMultipleLastDays() {
      assertThrows(ParseException.class, () -> CronExpression.parse("0 0 9 L,LW * ?"));
   }

   @Test
   void yearFieldBoundsTheSchedule() throws ParseException {
      CronExpression expression = CronExpression.parse("0 0 0 1 1 ? 2030");
      assertEquals("2030-01-01T00:00:00Z", Instant.ofEpochMilli(expression.nextAfter(iso("2026-01-01T00:00:00Z"))).toString());
      assertEquals(-1L, expression.nextAfter(iso("2031-01-01T00:00:00Z")));
   }

   @Test
   void impossibleDateNeverFires() throws ParseException {
      assertEquals(-1L, CronExpression.parse("0 0 0 30 2 ?").nextAfter(iso("2026-01-01T00:00:00Z")));
   }

   @Test
   void honoursConfiguredTimeZone() throws ParseException {
      CronExpression expression = CronExpression.parse("0 0 12 * * ?").inTimeZone(TimeZone.getTimeZone("Europe/Amsterdam"));
      assertEquals("2026-01-01T11:00:00Z", Instant.ofEpochMilli(expression.nextAfter(iso("2026-01-01T00:00:00Z"))).toString());
   }

   @Test
   void skipsNonexistentDstTimes() throws ParseException {
      CronExpression expression = CronExpression.parse("0 30 2 * * ?").inTimeZone(TimeZone.getTimeZone("America/New_York"));
      long first = expression.nextAfter(iso("2026-03-07T05:00:00Z"));
      assertEquals("2026-03-07T07:30:00Z", Instant.ofEpochMilli(first).toString());
      assertEquals("2026-03-09T06:30:00Z", Instant.ofEpochMilli(expression.nextAfter(first)).toString());
   }

   @Test
   void rejectsSecondOutOfRange() {
      assertThrows(ParseException.class, () -> CronExpression.parse("61 * * * * ?"));
   }

   @Test
   void rejectsUnknownWeekday() {
      assertThrows(ParseException.class, () -> CronExpression.parse("0 0 12 * * FOO"));
   }

   @Test
   void rejectsTooManyFields() {
      assertThrows(ParseException.class, () -> CronExpression.parse("0 0 12 ? * * 2026 extra"));
   }

   @Test
   void rejectsQuestionMarkOutsideDayFields() {
      assertThrows(ParseException.class, () -> CronExpression.parse("? 0 12 * * ?"));
   }
}
