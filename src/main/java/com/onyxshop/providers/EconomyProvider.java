package com.onyxshop.providers;

import com.onyxshop.OnyxShop;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.exceptions.EconomyLoadException;
import org.bukkit.OfflinePlayer;

/**
 * Economy backend abstraction (Vault and direct hooks); prices are always handled in the
 * backend's native balance unit and rounded by {@link #round(double)}.
 */
public interface EconomyProvider {
   void setup(OnyxShop plugin) throws EconomyLoadException;

   double getBalance(OfflinePlayer offlinePlayer);

   void depositBalance(OfflinePlayer offlinePlayer, double balance);

   boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance);

   EcoType getType();

   String getPlural();

   String getSingular();

   String getFriendly();

   boolean isDecimal();

   boolean doWait();

   double round(double amount);

   String formatPrice(double price);

   void formatPlaceholders();
}
