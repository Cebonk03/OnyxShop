package com.onyxshop.events.delayed;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import com.onyxshop.OnyxShop;
import com.onyxshop.events.api.ProviderLoadEvent;
import com.onyxshop.methodes.SendMessage;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * Defers plugin startup work until the named providers have loaded, or runs it after a timeout
 * fallback so startup cannot hang forever.
 */
public class DelayedLoadListener implements Listener {
   private boolean enabled;
   private final Runnable onComplete;
   private final Set<DelayedLoadListener.Type> loaded = new HashSet<>();
   private final Set<DelayedLoadListener.Type> waitFor = new HashSet<>();

   public DelayedLoadListener(
      OnyxShop plugin, Runnable task, boolean waitForItems, boolean waitForSpawners, boolean waitForEconomy, boolean waitForPlaceholders
   ) {
      SendMessage.infoMessage("Providers not enabled yet, waiting...");
      this.onComplete = task;
      if (waitForItems) {
         this.waitFor.add(DelayedLoadListener.Type.ITEMS);
      }

      if (waitForSpawners) {
         this.waitFor.add(DelayedLoadListener.Type.SPAWNERS);
      }

      if (waitForEconomy) {
         this.waitFor.add(DelayedLoadListener.Type.ECONOMY);
      }

      if (waitForPlaceholders) {
         this.waitFor.add(DelayedLoadListener.Type.PLACEHOLDERS);
      }

      plugin.runTaskLater(this::fallBack, 100L);
   }

   @EventHandler
   public void onLoad(ProviderLoadEvent event) {
      this.loaded.add(event.getProviderType());
      if (this.loaded.containsAll(this.waitFor)) {
         this.enabled = true;
         this.onComplete.run();
         this.unregister();
      } else {
         SendMessage.logDebugMessage(event.getProviderType().name() + " provider loaded, waiting...");
      }
   }

   private void unregister() {
      ProviderLoadEvent.getHandlerList().unregister(this);
   }

   private void fallBack() {
      if (!this.enabled) {
         SendMessage.warnMessage(
            "Provider(s) "
               + Arrays.toString(this.waitFor.stream().filter(providerType -> !this.loaded.contains(providerType)).toArray())
               + " not enabled yet after waiting for server to finish, loading now..."
         );
         this.onComplete.run();
      }
   }

   /**
    * Optional providers that can gate delayed startup work.
    */
   public static enum Type {
      ITEMS,
      SPAWNERS,
      ECONOMY,
      PLACEHOLDERS;

      private Type() {
      }
   }
}
