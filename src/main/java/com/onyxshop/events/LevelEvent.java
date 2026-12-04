package com.onyxshop.events;

import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.files.Lang;
import com.onyxshop.files.Translatable;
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
      Player player = event.getPlayer();
      double standardReward = ConfigManager.getConfig().getDouble("leveleventmoney5/10/15");
      double highTierReward = ConfigManager.getConfig().getDouble("leveleventmoney20/25/30");
      Translatable standardMessage = Lang.LEVEL_EVENT_MESSAGE.get(player).replace("%amount%", OnyxShop.getInstance().formatPrice((EcoType)null, standardReward));
      Translatable highTierMessage = Lang.LEVEL_EVENT_MESSAGE.get(player).replace("%amount%", OnyxShop.getInstance().formatPrice((EcoType)null, highTierReward));
      if (ConfigManager.getConfig().getBoolean("enable-levelevent")) {
         if (player.getLevel() == 5) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, standardMessage);
         } else if (player.getLevel() == 10) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, standardMessage);
         } else if (player.getLevel() == 15) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, standardMessage);
         } else if (player.getLevel() == 20) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, highTierMessage);
         } else if (player.getLevel() == 25) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, highTierMessage);
         } else if (player.getLevel() == 30) {
            OnyxShop.getInstance().getEcoHandler().getDefaultProvider().depositBalance(player, standardReward);
            SendMessage.chatToPlayer(player, highTierMessage);
         }
      }
   }
}
