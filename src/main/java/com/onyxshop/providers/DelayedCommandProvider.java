package com.onyxshop.providers;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ScheduleCache;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.CommandHelper;
import com.onyxshop.util.TimeUtils;
import org.bukkit.entity.Player;

/**
 * Re-schedules commands that were persisted while the server was offline and keeps an in-memory
 * batch of commands waiting for execution. All scheduling is delegated to the plugin scheduler so
 * the class itself is only touched from the server thread.
 */
public class DelayedCommandProvider {
   private final OnyxShop plugin;
   private final List<ScheduleCache.DelayedCommand> delayedCommands = new ArrayList<>();

   public DelayedCommandProvider(OnyxShop plugin) {
      this.plugin = plugin;
   }

   /**
    * Replays persisted delayed commands: overdue ones run on the next tick, future ones are
    * re-scheduled, and everything is dropped from the persistence cache afterwards.
    */
   public void loadDelayedCommands() {
      int loadedCount = 0;

      for (ScheduleCache.Schedule schedule : this.plugin.getScheduleCache().getDelayedCommands()) {
         ScheduleCache.DelayedCommand delayedCommand = (ScheduleCache.DelayedCommand)schedule;
         loadedCount++;
         long nowMillis = new Date().toInstant().toEpochMilli();
         if (delayedCommand.getNextRun() < nowMillis) {
            SendMessage.logDebugMessage(
               "Delayed command('"
                  + delayedCommand.getTask()
                  + "') for player '"
                  + this.getPlayer(delayedCommand)
                  + "' ended at "
                  + TimeUtils.getDateTime(delayedCommand.getNextRun())
                  + " when server was offline, executing command when server finishes loading..."
            );
            this.plugin.runTaskLater(() -> {
               try {
                  CommandHelper.executeDelayedCommand(delayedCommand);
               } finally {
                  this.plugin.getScheduleCache().removeDelayedCommand(delayedCommand);
               }
            }, 40L);
         } else {
            this.scheduleDelayedCommand(delayedCommand, delayedCommand.getNextRun() - nowMillis);
         }
      }

      if (loadedCount != 0) {
         SendMessage.infoMessage("Completed loading " + loadedCount + " cached scheduled command(s)");
      }
   }

   private void scheduleDelayedCommand(ScheduleCache.DelayedCommand delayedCommand, long delayMillis) {
      SendMessage.logDebugMessage(
         "Scheduling delayed command('"
            + delayedCommand.getTask()
            + "') for player '"
            + this.getPlayer(delayedCommand)
            + "' in "
            + TimeUtils.getReadableTime(delayMillis)
            + "("
            + TimeUtils.getDateTime(delayedCommand.getNextRun())
            + ")"
      );
      this.plugin.runTaskLater(() -> {
         try {
            CommandHelper.executeDelayedCommand(delayedCommand);
         } finally {
            this.plugin.getScheduleCache().removeDelayedCommand(delayedCommand);
         }
      }, delayMillis / 1000L * 20L);
   }

   private String getPlayer(ScheduleCache.DelayedCommand delayedCommand) {
      Map args = delayedCommand.getArgs();
      return args.keySet().contains("player") ? (String)args.get("player") : (String)args.get("uuid");
   }

   /**
    * Queues a purchase/sell command payload; {@code priceText} and {@code amount} are stored as
    * metadata for the deferred command to consume.
    */
   public void addDelayedCommand(String command, long delayMillis, final ShopItem shopItem, final Player player, final String priceText, final int amount) {
      this.delayedCommands.add(new ScheduleCache.DelayedCommand(new Date().toInstant().toEpochMilli() + delayMillis, command, new HashMap<String, String>() {
         {
            this.put("item", shopItem.getItemPath());
            this.put("price", priceText);
            this.put("amount", String.valueOf(amount));
            this.put("player", player.getName());
            this.put("uuid", player.getUniqueId().toString());
         }
      }));
   }

   /**
    * Queues a command for a display item (no price metadata is attached).
    */
   public void addDelayedCommand(String command, long delayMillis, final DisplayItem displayItem, final Player player) {
      this.delayedCommands.add(new ScheduleCache.DelayedCommand(new Date().toInstant().toEpochMilli() + delayMillis, command, new HashMap<String, String>() {
         {
            if (displayItem != null) {
               this.put("item", displayItem.getItemPath());
            }

            this.put("player", player.getName());
            this.put("uuid", player.getUniqueId().toString());
         }
      }));
   }

   /**
    * Persists only the still-pending commands; expired entries stay in memory until they run.
    */
   public void cacheDelayedCommands() {
      long nowMillis = new Date().toInstant().toEpochMilli();
      ArrayList pendingCommands = new ArrayList();

      for (ScheduleCache.DelayedCommand delayedCommand : this.delayedCommands) {
         if (delayedCommand.getNextRun() > nowMillis) {
            pendingCommands.add(delayedCommand);
         }
      }

      this.plugin.getScheduleCache().cacheDelayedCommands(pendingCommands);
   }
}
