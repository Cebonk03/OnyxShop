package com.onyxshop.providers;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.database.types.MySQL;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.cron.CronExpression;
import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * In-process cron scheduler for restock and rotation jobs, replacing the shaded Quartz scheduler.
 * Expressions are evaluated once per second on the server thread; jobs missed while the server was
 * paused coalesce into a single run. On a MySQL/PostgreSQL network only the lease-holding server
 * performs the side effects, while every server still advances its own next fire time.
 */
public class ScheduleManager {
   private final OnyxShop plugin;
   private final Map<Key, CronJob> jobs = new ConcurrentHashMap<>();
   private final Object coordinatorLock = new Object();
   private volatile CronCoordinator coordinator;
   private volatile ScheduledTask ticker;
   private volatile boolean stopped;

   public ScheduleManager(OnyxShop plugin) {
      this.plugin = plugin;
   }

   /**
    * Callback of a scheduled cron job. {@code leader} is false on a cluster follower, which must
    * only refresh local state instead of performing the side effect.
    */
   public interface CronTask {
      void run(boolean leader, long nextFireMillis);
   }

   /**
    * Registers (or replaces) the job identified by {@code group} and {@code name}. Returns the next
    * fire time in epoch millis, or {@code -1} when the expression never fires again.
    */
   public long schedule(String name, String group, String cronExpression, CronTask task) {
      CronExpression expression;
      try {
         expression = CronExpression.parse(cronExpression).inTimeZone(ConfigManager.getSchedulerTimeZone());
      } catch (ParseException exception) {
         throw new IllegalArgumentException("Invalid cron expression '" + cronExpression + "': " + exception.getMessage(), exception);
      }

      long nextFire = expression.nextAfter(System.currentTimeMillis());
      Key key = new Key(name, group);
      if (nextFire < 0L) {
         this.jobs.remove(key);
         return -1L;
      }

      this.jobs.put(key, new CronJob(key, expression, task, nextFire));
      this.coordinator();
      this.startTicker();
      return nextFire;
   }

   public Long getNextFire(String name, String group) {
      CronJob job = this.jobs.get(new Key(name, group));
      return job == null || job.nextFire < 0L ? null : job.nextFire;
   }

   public boolean deleteJob(String name, String group) {
      return this.jobs.remove(new Key(name, group)) != null;
   }

   public boolean isClusterLeader() {
      return this.coordinator().isLeader();
   }

   public boolean isClustered() {
      return this.coordinator() instanceof DatabaseCronCoordinator;
   }

   /**
    * Parses a cron expression and returns its next (up to) five fire times; an empty list means
    * the expression never fires again.
    */
   public LinkedList<Date> validate(String cronExpression) {
      CronExpression expression;
      try {
         expression = CronExpression.parse(cronExpression).inTimeZone(ConfigManager.getSchedulerTimeZone());
      } catch (ParseException exception) {
         throw new IllegalArgumentException("Invalid cron expression '" + cronExpression + "': " + exception.getMessage(), exception);
      }

      LinkedList<Date> fireTimes = new LinkedList<>();
      long next = expression.nextAfter(System.currentTimeMillis());

      for (int index = 0; index < 5 && next >= 0L; index++) {
         fireTimes.add(new Date(next));
         next = expression.nextAfter(next);
      }

      return fireTimes;
   }

   public void end() {
      synchronized (this) {
         this.stopped = true;
         if (this.ticker != null) {
            this.ticker.cancel();
            this.ticker = null;
         }

         this.jobs.clear();
      }

      synchronized (this.coordinatorLock) {
         if (this.coordinator != null) {
            this.coordinator.stop();
         }
      }
   }

   private CronCoordinator coordinator() {
      CronCoordinator current = this.coordinator;
      if (current != null) {
         return current;
      }

      synchronized (this.coordinatorLock) {
         current = this.coordinator;
         if (current == null) {
            Database database = this.plugin.getProviderManager().getDatabase();
            current = database instanceof MySQL || database instanceof PostgreSQL
               ? new DatabaseCronCoordinator(this.plugin, database)
               : new LocalCronCoordinator();
            this.coordinator = current;
         }

         return current;
      }
   }

   private synchronized void startTicker() {
      if (this.ticker == null) {
         this.ticker = this.plugin.runTaskTimer(this::tick, 20L, 20L);
      }
   }

   private void tick() {
      if (this.stopped) {
         return;
      }

      long now = System.currentTimeMillis();
      List<CronJob> due = new ArrayList<>();

      for (CronJob job : this.jobs.values()) {
         if (job.nextFire >= 0L && job.nextFire <= now) {
            due.add(job);
         }
      }

      if (due.isEmpty()) {
         return;
      }

      boolean leader = this.coordinator().isLeader();
      for (CronJob job : due) {
         if (this.jobs.get(job.key) != job) {
            continue;
         }

         long next = job.expression.nextAfter(now);
         job.nextFire = next;

         try {
            job.task.run(leader, next < 0L ? now : next);
         } catch (RuntimeException exception) {
            SendMessage.warnMessage("Failed to run cron job '" + job.key.group + ":" + job.key.name + "'");
            exception.printStackTrace();
         }

         if (next < 0L) {
            this.jobs.remove(job.key, job);
            SendMessage.logDebugMessage("Removed exhausted cron job '" + job.key.group + ":" + job.key.name + "'");
         }
      }
   }

   private static final class Key {
      private final String name;
      private final String group;

      private Key(String name, String group) {
         this.name = name;
         this.group = group;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (other != null && this.getClass() == other.getClass()) {
            Key key = (Key)other;
            return this.name.equals(key.name) && this.group.equals(key.group);
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.name, this.group);
      }
   }

   private static final class CronJob {
      private final Key key;
      private final CronExpression expression;
      private final CronTask task;
      private volatile long nextFire;

      private CronJob(Key key, CronExpression expression, CronTask task, long nextFire) {
         this.key = key;
         this.expression = expression;
         this.task = task;
         this.nextFire = nextFire;
      }
   }

   /**
    * Identity of a scheduled restock target: the section/item path plus the limit mode
    * (1 = global, 2 = per-player).
    */
   public static class Item {
      public final String section;
      public final String path;
      public final int mode;

      public Item(String itemId, int mode) {
         String[] pathParts = itemId.split("\\.", 2);
         this.section = pathParts[0];
         this.path = pathParts[1];
         this.mode = mode;
      }

      public String getItemPath() {
         return this.section + "." + this.path;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (other != null && this.getClass() == other.getClass()) {
            ScheduleManager.Item item = (ScheduleManager.Item)other;
            return this.section.equals(item.section) && this.path.equals(item.path) && this.mode == item.mode;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.section, this.path, this.mode);
      }
   }
}
