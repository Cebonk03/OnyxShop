package com.onyxshop.objects.jobs;

import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.types.RotatingShop;
import org.quartz.Job;
import org.quartz.JobExecutionContext;

public class RotationJob implements Job {
   public RotationJob() {
   }

   @Override
   public void execute(JobExecutionContext jobExecutionContext) {
      String text = (String)jobExecutionContext.getJobDetail().getJobDataMap().get("section");
      OnyxShop plugin = OnyxShop.getInstance();
      Object section = plugin.getSection(text);
      if (!(section instanceof RotatingShop)) {
         // The shop was removed or changed to a non-rotating type while this Quartz job was
         // still registered. Delete it instead of NPE-ing/CastException-ing on every fire.
         plugin.getScheduleManager().deleteJob(text + "_JOB", "ONYX_ROTATING_SHOP");
         SendMessage.logDebugMessage("Removed stale rotation cron job for missing shop '" + text + "'");
         return;
      }

      RotatingShop rotatingShop = (RotatingShop)section;
      plugin.runTask(() -> rotatingShop.forceRotate(false));
      SendMessage.logDebugMessage("Cron task for rotating shop '" + text + "' completed and will next schedule at " + jobExecutionContext.getTrigger().getNextFireTime());
   }
}
