package com.onyxshop.commands.base;

import java.util.List;
import com.onyxshop.OnyxShop;

/**
 * Variant of {@link PluginCommand} that registers one or more command aliases on top of the
 * primary command name. All other behavior (permission, disabled worlds, gamemode gating) is
 * inherited unchanged.
 */
public abstract class PluginCommands extends PluginCommand {
   public PluginCommands(
      OnyxShop plugin, String command, String description, String usage, String permission, List<String> aliases, List<String> disabledWorlds
   ) {
      super(plugin, command, description, usage, permission, disabledWorlds);
      this.setAliases(aliases);
   }
}
