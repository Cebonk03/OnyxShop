package com.onyxshop.objects.navbar;

import java.util.List;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.objects.ShopSearch;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.Transaction;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
* Contract for anything that can occupy a navbar slot. Implementations resolve their display
* stack, visibility, and click action for the current page and player.
*/
public interface NavItem {
   boolean isDisabled();

   boolean isCloseMenu();

   boolean isOnlyGeyser();

   boolean isStatic(int page, int totalPages);

   NavBar.ItemAction getAction();

   NavBar.ItemAction getAction(int page, int totalPages);

   List<String> getCommands();

   List<String> getCommands(int page);

   ItemStack getItem(Player player);

   ItemStack getItem(Player player, EcoType ecoType, int page, int totalPages);

   ItemStack getItem(Player player, Transaction.Mode mode, ShopItem shopItem, EcoType ecoType);

   ItemStack getItem(Player player, EcoType ecoType, ShopSearch.QueryMethod queryMethod, int page, int totalPages);

   String getBedrockTexture();

   String getBedrockTexture(int page, int totalPages);
}
