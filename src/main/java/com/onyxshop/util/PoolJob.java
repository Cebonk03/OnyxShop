package com.onyxshop.util;

import java.util.ArrayList;
import java.util.Collection;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ScheduledRestockJob;

/**
 * A batch of restock jobs executed together on the plugin's killable pool.
 * {@link #execute()} runs jobs in insertion order, catching per-job failures so
 * the batch continues; {@code running}/{@code completed} expose progress to
 * callers polling the batch.
 */
public class PoolJob {
   private final int id;
   private final Collection<ScheduledRestockJob> jobs = new ArrayList<>();
   public boolean running = false;
   public boolean completed = false;

   public PoolJob(int poolId) {
      this.id = poolId;
   }

   public int addAndGetSize(ScheduledRestockJob scheduledRestockJob) {
      this.jobs.add(scheduledRestockJob);
      return this.jobs.size();
   }

   public void execute() {
      this.running = true;
      int jobIndex = 0;

      for (ScheduledRestockJob scheduledRestockJob : this.jobs) {
         try {
            scheduledRestockJob.execute();
         } catch (Exception exception) {
            SendMessage.warnMessage("Failed to execute task " + jobIndex + " from pool job:");
            exception.printStackTrace();
         }

         jobIndex++;
      }

      this.completed = true;
   }
}
