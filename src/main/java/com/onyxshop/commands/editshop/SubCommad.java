package com.onyxshop.commands.editshop;

import java.util.List;
import org.bukkit.command.CommandSender;

/**
 * A single {@code /editshop} sub-command. Each implementation exposes its name, description,
 * usage syntax and permission node, then handles its own argument parsing and tab
 * completion. The plugin only dispatches to a sub-command whose
 * {@link #hasPermission(CommandSender)} passes.
 */
public abstract class SubCommad {
   public SubCommad() {
   }

   public abstract String getName();

   public abstract String getDescription();

   public abstract String getSyntax();

   public abstract boolean hasPermission(CommandSender sender);

   public abstract void perform(Object sender, String[] args);

   public abstract List<String> getTabCompletion(String[] args);
}
