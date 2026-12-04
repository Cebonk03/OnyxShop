package com.onyxshop.objects.jobs;

import com.onyxshop.OnyxShop;
import org.quartz.Job;
import org.quartz.JobExecutionContext;

/**
* Scheduled job that refreshes one item's sell-limit counter for a single restock mode.
*/
public class RestockItemLimit implements Job {
   public RestockItemLimit() {
   }

   @Override
   public void execute(JobExecutionContext jobExecutionContext) {
      int mode = (Integer)jobExecutionContext.getJobDetail().getJobDataMap().get("mode");
      String itemPath = (String)jobExecutionContext.getJobDetail().getJobDataMap().get("item");
      java.util.Date next = jobExecutionContext.getTrigger().getNextFireTime();
      OnyxShop.getInstance().getJobPoolProvider().executeRestockItemLimit(itemPath, mode, next == null ? System.currentTimeMillis() : next.getTime());
   }
}
