package com.onyxshop.objects.jobs;

import com.onyxshop.OnyxShop;
import org.quartz.Job;
import org.quartz.JobExecutionContext;

/**
* Scheduled job that refills one item's limited stock for a single restock mode.
*/
public class RestockItemStock implements Job {
   public RestockItemStock() {
   }

   @Override
   public void execute(JobExecutionContext jobExecutionContext) {
      int mode = (Integer)jobExecutionContext.getJobDetail().getJobDataMap().get("mode");
      String itemPath = (String)jobExecutionContext.getJobDetail().getJobDataMap().get("item");
      java.util.Date next = jobExecutionContext.getTrigger().getNextFireTime();
      OnyxShop.getInstance().getJobPoolProvider().executeRestockItemStock(itemPath, mode, next == null ? System.currentTimeMillis() : next.getTime());
   }
}
