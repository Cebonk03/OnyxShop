package com.onyxshop.providers;

/**
 * Single-server coordinator: the only running server always owns the cron tasks. Used for SQLite
 * and for the no-database case.
 */
public final class LocalCronCoordinator implements CronCoordinator {
   @Override
   public boolean isLeader() {
      return true;
   }

   @Override
   public void stop() {
   }
}
