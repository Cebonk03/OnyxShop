package com.onyxshop.providers.requirements.items.quest;

import com.onyxshop.OnyxShop;
import org.bukkit.entity.Player;

/**
 * Adapter for a supported quest plugin; implementations are looked up reflectively so the plugin
 * still loads when no quest plugin is installed.
 */
public interface QuestProvider {
   void init(OnyxShop plugin, QuestManager questManager);

   boolean isReady();

   String getName();

   boolean isLoaded(String questId);

   String getQuestName(String name);

   boolean hasCompleted(Player player, String questId);
}
