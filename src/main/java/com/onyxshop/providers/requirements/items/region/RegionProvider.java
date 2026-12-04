package com.onyxshop.providers.requirements.items.region;

import com.onyxshop.OnyxShop;
import org.bukkit.entity.Player;

/**
 * Adapter for a supported region plugin; implementations are looked up reflectively.
 */
public interface RegionProvider {
   void init(OnyxShop plugin, RegionManager regionManager);

   boolean isReady();

   String getName();

   boolean isLoaded(String regionId);

   String getRegionName(String name);

   boolean isInsideRegion(Player player, String regionId);
}
