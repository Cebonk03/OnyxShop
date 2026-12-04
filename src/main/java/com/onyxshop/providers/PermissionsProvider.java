package com.onyxshop.providers;

import com.onyxshop.OnyxShop;
import com.onyxshop.util.exceptions.PermissionsHookException;

/**
 * Permissions backend abstraction used to resolve a player's primary group name.
 * Implementations defer plugin hook setup until {@link #setup(OnyxShop)} is called.
 */
public interface PermissionsProvider {
   void setup(OnyxShop plugin) throws PermissionsHookException;

   String getName();

   String getGroupName(String name);
}
