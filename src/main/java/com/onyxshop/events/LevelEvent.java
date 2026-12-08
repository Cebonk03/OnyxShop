package com.onyxshop.events;

import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.EcoType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLevelChangeEvent;

/**
 * Pays the configured money reward when a player reaches a reward level.
 */
public class LevelEvent implements Listener {
   public LevelEvent() {
   }

   @EventHandler
   public void onPlayerLevelChange(PlayerLevelChangeEvent event) {
      if (!ConfigManager.getModules().getBoolean("events.level-rewards.enabled")) {
         return;
      }

      Player player = event.getPlayer();
      double reward = ConfigManager.getModules().getDouble("events.level-rewards.rewards." + player.getLevel(), -1.0);
      if (reward < 0.0) {
         return;
      }

      OnyxShop plugin = OnyxShop.getInstance();
      plugin.getEcoHandler().getDefaultProvider().depositBalance(player, reward);
      SendMessage.chatToPlayer(player, Lang.LEVEL_EVENT_MESSAGE.get(player).replace("%amount%", plugin.formatPrice((EcoType)null, reward)));
   }
}
