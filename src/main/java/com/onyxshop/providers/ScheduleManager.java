package com.onyxshop.providers;

import java.util.Date;
import java.util.TimeZone;
import java.util.LinkedList;
import java.util.Objects;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.jobs.RestockItemLimit;
import com.onyxshop.objects.jobs.RestockItemStock;
import com.onyxshop.objects.jobs.RotationJob;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.quartz.impl.StdSchedulerFactory;

/**
 * Wraps the Quartz scheduler used for restock and rotation cron jobs. Only the three supported job
 * classes are accepted by {@link #schedule}; the scheduler is created lazily on first use.
 */
public class ScheduleManager {
   private Scheduler scheduler;
   private final OnyxShop plugin;

   public ScheduleManager(OnyxShop plugin) {
      this.plugin = plugin;
   }

   private Scheduler getScheduler() {
      if (this.scheduler == null) {
         try {
            this.scheduler = new StdSchedulerFactory().getScheduler();
            this.scheduler.start();
         } catch (SchedulerException exception) {
            SendMessage.warnMessage("A unknown error occurred while creating a new cron scheduler");
            exception.printStackTrace();
         }
      }

      return this.scheduler;
   }

   public Date schedule(JobDetail jobDetail, Trigger trigger) throws SchedulerException {
      Class type = jobDetail.getJobClass();
      try {
         if (type == RestockItemStock.class) {
            return this.getScheduler().scheduleJob(jobDetail, trigger);
         } else if (type == RestockItemLimit.class) {
            return this.getScheduler().scheduleJob(jobDetail, trigger);
         } else {
            return type == RotationJob.class ? this.getScheduler().scheduleJob(jobDetail, trigger) : null;
         }
      } catch (SchedulerException exception) {
         exception.printStackTrace();
         return null;
      }
   }

   public boolean hasJob(JobKey jobKey) {
      try {
         return this.getScheduler().checkExists(jobKey);
      } catch (SchedulerException exception) {
         return false;
      }
   }

   public Trigger getJob(TriggerKey triggerKey) {
      try {
         return this.getScheduler().getTrigger(triggerKey);
      } catch (SchedulerException exception) {
         return null;
      }
   }

   public Date reschedule(TriggerKey triggerKey, Trigger trigger) throws SchedulerException {
      return this.getScheduler().rescheduleJob(triggerKey, trigger);
   }

   public boolean deleteJob(String name, String group) {
      try {
         return this.getScheduler().deleteJob(new JobKey(name, group));
      } catch (SchedulerException exception) {
         return false;
      }
   }

   public Long getNextFire(TriggerKey triggerKey) {
      try {
         Trigger trigger = this.getScheduler().getTrigger(triggerKey);
         Date nextFire = trigger == null ? null : trigger.getNextFireTime();
         return nextFire == null ? null : nextFire.toInstant().toEpochMilli();
      } catch (SchedulerException exception) {
         return null;
      }
   }

   /**
    * Parses a cron expression and returns its next (up to) five fire times; an empty list means
    * the expression never fires again.
    */
   public LinkedList<Date> validate(String cronExpression) {
      CronTrigger cronTrigger = TriggerBuilder.newTrigger().withSchedule(CronScheduleBuilder.cronSchedule(cronExpression).inTimeZone(TimeZone.getTimeZone(ConfigManager.getConfig().getString("scheduler.timezone", "UTC")))).build();
      LinkedList fireTimes = new LinkedList();
      Date date = cronTrigger.getFireTimeAfter(new Date());
      if (date == null) {
         return fireTimes;
      } else {
         fireTimes.add(date);

         for (int index = 0; index < 5; index++) {
            date = cronTrigger.getFireTimeAfter(date);
            if (date == null) {
               break;
            }

            fireTimes.add(date);
         }

         return fireTimes;
      }
   }

   public void end() {
      if (this.scheduler != null) {
         try {
            SendMessage.logDebugMessage("Stopping cron scheduler, this can take some time if existing jobs are running...");
            this.scheduler.shutdown(true);
         } catch (SchedulerException exception) {
            SendMessage.warnMessage("A error occurred while stopping the cron scheduler");
            exception.printStackTrace();
         }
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
