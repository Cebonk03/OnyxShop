package com.onyxshop.providers.requirements;

import org.bukkit.entity.Player;

/**
 * A single condition a player must satisfy before a shop item may be bought or sold.
 * Implementations are immutable after construction: state is parsed once at load time and
 * every check is evaluated lazily against the live {@link Player}.
 */
public interface ItemRequirement {
   /**
    * Whether the player currently satisfies this requirement.
    */
   boolean isMet(Player player);

   /**
    * Renders the requirement's lore lines for the player's shop display.
    *
    * @param useFastLore request the pre-serialized lore form (NBT strings on Spigot, JSON
    *                    components on Paper) instead of plain text
    * @param forcePlainLore keep plain text even when the fast form was requested
    */
   String[] getLore(Player player, boolean useFastLore, boolean forcePlainLore);

   void sendNotMetMessage(Player player);
}
