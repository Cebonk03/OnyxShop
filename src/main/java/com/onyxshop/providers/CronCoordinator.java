package com.onyxshop.providers;

/**
 * Decides which server in a network owns the cron tasks. Every server still evaluates its cron
 * expressions so countdowns stay live, but only the leader performs the side effects.
 */
public interface CronCoordinator {
   boolean isLeader();

   void stop();
}
