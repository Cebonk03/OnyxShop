package com.onyxshop.events.delayed;

import com.onyxshop.util.exceptions.EconomyLoadException;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.util.exceptions.ItemRequirementLoadException;

/**
 * Callback for work that must wait until the relevant optional providers are loaded.
 */
public interface DelayedItemProvider {
   void load() throws EconomyLoadException, ItemRequirementLoadException;

   String getPath();
}
