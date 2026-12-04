package com.onyxshop.objects.jobs;

import com.onyxshop.OnyxShop;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.shops.types.RotatingShop;
import org.quartz.Job;
import org.quartz.JobExecutionContext;

/**
* Scheduled job that rotates one shop section to its next page or item set.
*/
public class RotationJob implements Job {
   public RotationJob() {
   }

   @Override
   public void execute(JobExecutionContext jobExecutionContext) {
      String sectionId = (String)jobExecutionContext.getJobDetail().getJobDataMap().get("section");
      OnyxShop plugin = OnyxShop.getInstance();
      Object section = plugin.getSection(sectionId);
      if (!(section instanceof RotatingShop)) {
         // The shop was removed or changed to a non-rotating type while this Quartz job was
         // still registered. Delete it instead of NPE-ing/CastException-ing on every fire.
         plugin.getScheduleManager().deleteJob(sectionId + "_JOB", "ONYX_ROTATING_SHOP");
         SendMessage.logDebugMessage("Removed stale rotation cron job for missing shop '" + sectionId + "'");
         return;
      }

      RotatingShop rotatingShop = (RotatingShop)section;
      plugin.runTask(() -> rotatingShop.forceRotate(false));
      SendMessage.logDebugMessage("Cron task for rotating shop '" + sectionId + "' completed and will next schedule at " + jobExecutionContext.getTrigger().getNextFireTime());
   }
}
