package com.onyxshop.objects;

import java.util.Collection;
import java.util.Map;
import com.onyxshop.providers.requirements.ItemRequirement;
import com.onyxshop.providers.requirements.RequirementType;
import com.onyxshop.providers.requirements.Requirements;
import com.onyxshop.util.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
* Common contract for anything a shop page can render: shop items and click actions. It exposes
* the configuration path, the display stack, lore, and the requirement/permission gate used
* before a player may interact with the entry.
*/
public interface DisplayItem {
   String section();

   String itemLoc();

   String getItemPath();

   String getDisplayname();

   ItemStack getShopItem();

   boolean hasPlaceholders();

   Map<Integer, Placeholder> getPlaceholders();

   Requirements getRequirements();

   boolean meetsRequirements(Player player, boolean silent);

   boolean hasItemRequirement(RequirementType requirementType);

   void addItemRequirement(ItemRequirement itemRequirement);

   void removeItemRequirement(ItemRequirement itemRequirement);

   void addItemRequirements(Collection<? extends ItemRequirement> itemRequirements);

   void removeItemRequirements(Collection<? extends ItemRequirement> itemRequirements);

   boolean hasItemError();

   boolean rotates();

   boolean isCloseMenu();

   boolean isDisplayItem();

   boolean isClickCommand();

   boolean canPurchase(Player player, String playerName, boolean silent);

   void updateSkullTexture(Object skullProfile, boolean applyToItemToGive);

   DisplayItem.DynamicLore getLore();

   /**
   * Produces the item lore on demand, allowing callers to choose an encoded fast path and a
   * plain fallback.
   */
   public interface DynamicLore {
      String[] get(boolean preferFastLore, boolean forcePlainLore);
   }
}
