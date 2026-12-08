package com.onyxshop.providers;

import java.sql.SQLException;
import java.util.UUID;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.Database;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.scheduler.ScheduledTask;

/**
 * Cluster coordinator for MySQL/PostgreSQL: the cron leader is whoever holds a short database lease.
 * A leader renews every two seconds and the lease lapses after six, so a crashed server is replaced
 * by the next heartbeat that finds the row expired. A database error drops leadership immediately
 * rather than risking two firing servers; the next successful heartbeat re-acquires it.
 */
public final class DatabaseCronCoordinator implements CronCoordinator {
   private static final long LEASE_MILLIS = 6000L;
   private static final long HEARTBEAT_PERIOD_TICKS = 40L;
   private static final long ERROR_LOG_INTERVAL_MILLIS = 60000L;

   private final Database database;
   private final String owner = UUID.randomUUID().toString();
   private final ScheduledTask heartbeatTask;
   private volatile boolean leader;
   private volatile boolean stopped;
   private volatile long leaseUntil;
   private long lastErrorLog;

   public DatabaseCronCoordinator(OnyxShop plugin, Database database) {
      this.database = database;
      this.heartbeat();
      this.heartbeatTask = plugin.runTaskAsyncTimer(this::heartbeat, HEARTBEAT_PERIOD_TICKS, HEARTBEAT_PERIOD_TICKS);
   }

   private synchronized void heartbeat() {
      if (this.stopped) {
         return;
      }

      long now = System.currentTimeMillis();
      long expires = now + LEASE_MILLIS;

      try {
         boolean granted = this.leader
            ? this.database.renewCronLease(this.owner, expires)
            : this.database.acquireCronLease(this.owner, now, expires);
         this.leader = granted;
         this.leaseUntil = granted ? expires : 0L;
      } catch (SQLException exception) {
         this.leader = false;
         this.leaseUntil = 0L;
         if (now - this.lastErrorLog >= ERROR_LOG_INTERVAL_MILLIS) {
            this.lastErrorLog = now;
            SendMessage.warnMessage("Failed to update the cron leader lease: " + exception.getMessage());
         }
      }
   }

   @Override
   public boolean isLeader() {
      return !this.stopped && this.leader && System.currentTimeMillis() < this.leaseUntil;
   }

   @Override
   public synchronized void stop() {
      this.stopped = true;
      this.leader = false;
      this.leaseUntil = 0L;
      this.heartbeatTask.cancel();

      try {
         this.database.releaseCronLease(this.owner);
      } catch (SQLException exception) {
         SendMessage.warnMessage("Failed to release the cron leader lease: " + exception.getMessage());
      }
   }
}
