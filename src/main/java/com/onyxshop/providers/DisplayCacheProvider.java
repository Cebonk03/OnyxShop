package com.onyxshop.providers;

import java.text.ParseException;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.types.PostgreSQL;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.ReflectUtil;
import com.onyxshop.util.TimeUtils;
import com.onyxshop.util.scheduler.ScheduledTask;
import org.bukkit.configuration.file.YamlConfiguration;
import org.spigotmc.SpigotConfig;

/**
 * Periodically refreshes the in-memory stock/limit/price display caches off the main thread.
 * The interval comes from the database display-cache setting; when it is invalid or disabled no
 * task is scheduled and {@code plugin.displayCache} is cleared so providers stop reading stale
 * snapshots.
 */
public class DisplayCacheProvider {
   private final OnyxShop plugin;
   private ScheduledTask task;

   public DisplayCacheProvider(OnyxShop plugin) {
      this.plugin = plugin;
      this.task = this.setupTask();
      // Invalid/DISABLED values return no task. Leaving the flag true would make providers read
      // caches that are never refreshed again (and made reload/stop NPE on task.cancel()).
      this.plugin.displayCache = this.task != null;
   }

   public void reload() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.task = this.setupTask();
      this.plugin.displayCache = this.task != null;
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
         this.task = null;
      }

      this.plugin.displayCache = false;
   }

   private ScheduledTask setupTask() {
      try {
         String cacheIntervalSpec = ConfigManager.getConfig()
            .getString((this.plugin.getProviderManager().getDatabase() instanceof PostgreSQL ? "postgresql" : "mysql") + ".display-cache", "AUTO");
         long time = cacheIntervalSpec.equals("AUTO") ? this.getBestInterval() : TimeUtils.getTime(cacheIntervalSpec) / 1000L * 20L;
         SendMessage.infoMessage("Successfully enabled database display cache with interval of " + TimeUtils.getReadableTime(time * 50L));
         return this.plugin.runTaskAsyncTimer(this::loadDisplayCache, 300L, time);
      } catch (ParseException exception) {
         SendMessage.warnMessage("Failed to enable display cache with reason: ");
         exception.printStackTrace();
         return null;
      }
   }

   private long getBestInterval() {
      long intervalTicks = 72000L;
      if (this.isBehindNetwork()) {
         intervalTicks = 1200L;
      }

      return intervalTicks;
   }

   private boolean isBehindNetwork() {
      try {
         return SpigotConfig.bungee
            || ((YamlConfiguration)ReflectUtil.invokeLegacyVersionMethod("getPaperConfig", this.plugin.getServer().spigot()))
               .getBoolean("proxies.velocity.enabled");
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to get paper config");
         exception.printStackTrace();
         return false;
      }
   }

   private void loadDisplayCache() {
      long startTime = System.currentTimeMillis();
      if (this.plugin.getLimitedStockProvider() != null) {
         this.plugin.getLimitedStockProvider().reloadDisplayCache();
      }

      if (this.plugin.getLimitedSellProvider() != null) {
         this.plugin.getLimitedSellProvider().reloadDisplayCache();
      }

      if (this.plugin.getDynamicPricingProvider() != null) {
         this.plugin.getDynamicPricingProvider().reloadDisplayCache();
      }
   }
}
