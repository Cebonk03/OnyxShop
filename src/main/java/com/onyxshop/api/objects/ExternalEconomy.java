package com.onyxshop.api.objects;

import com.onyxshop.providers.economys.ExternalEconomyProvider;
import org.bukkit.OfflinePlayer;

/**
 * Base class for add-ons that provide an economy implementation to OnyxShop. Register an instance
 * through {@link com.onyxshop.api.events.EconomyPreLoadEvent#registerExternal(ExternalEconomy)}
 * during startup.
 */
public abstract class ExternalEconomy extends ExternalEconomyProvider {
   public ExternalEconomy() {
   }

   @Override
   public abstract double getBalance(OfflinePlayer offlinePlayer);

   @Override
   public abstract void depositBalance(OfflinePlayer offlinePlayer, double balance);

   @Override
   public abstract boolean withdrawBalance(OfflinePlayer offlinePlayer, double balance);

   @Override
   public abstract String getName();

   @Override
   public abstract String getPlural();

   @Override
   public abstract String getSingular();

   @Override
   public abstract String getFriendly();

   @Override
   public abstract boolean isDecimal();
}
