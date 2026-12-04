package com.onyxshop.commands.editshop.subcommands.shopstands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.commands.editshop.Methods;
import com.onyxshop.commands.editshop.SubCommad;
import com.onyxshop.files.Lang;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.stands.Stand;
import com.onyxshop.util.PermissionsCache;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

/**
 * {@code /editshop shopstands destroy <stand-id>} — removes the display stand with the given
 * id from the server.
 */
public class Destroy extends SubCommad {
   private final Methods methods;
   private final OnyxShop plugin;

   public Destroy(OnyxShop plugin, Methods methods) {
      this.plugin = plugin;
      this.methods = methods;
   }

   @Override
   public String getName() {
      return "destroy";
   }

   @Override
   public String getDescription() {
      return Lang.EDITSHOP_SHOPSTANDS_DESTROY_SUBCOMMAND_DESC.get().getLegacy();
   }

   @Override
   public String getSyntax() {
      return Lang.EDITSHOP_SHOPSTANDS_DESTROY_SUBCOMMAND_SYNTAX.get().getLegacy();
   }

   @Override
   public boolean hasPermission(CommandSender sender) {
      return PermissionsCache.hasPermission(sender, "OnyxShop.editshop.shopstands." + this.getName());
   }

   @Override
   public void perform(Object sender, String[] args) {
      if (args.length > 2) {
         int standId;
         try {
            standId = Integer.parseInt(args[2]);
         } catch (NumberFormatException exception) {
            SendMessage.warnMessage(sender, Lang.NO_VALID_AMOUNT.get());
            return;
         }

         Stand stand = this.plugin.getStandProvider().getStand(standId);
         if (stand == null) {
            SendMessage.warnMessage(sender, Lang.UNKNOWN_SHOP_STAND_ID.get().replace("%id%", String.valueOf(standId)));
         } else {
            this.plugin.getStandProvider().destroy(stand);
            SendMessage.infoMessage(sender, Lang.REMOVED_SHOP_STAND.get().replace("%location%", stand.getLoc().toString()));
         }
      } else {
         SendMessage.sendMessage(sender, this.getSyntax());
      }
   }

   @Override
   public List<String> getTabCompletion(String[] args) {
      switch (args.length) {
         case 3:
            if (!args[2].isEmpty()) {
               ArrayList suggestions = new ArrayList();
               StringUtil.copyPartialMatches(
                  args[2], this.plugin.getStandProvider().getStands().stream().map(element -> String.valueOf(element.getId())).collect(Collectors.toList()), suggestions
               );
               Collections.sort(suggestions);
               return suggestions;
            }

            return this.plugin.getStandProvider().getStands().stream().map(element -> String.valueOf(element.getId())).collect(Collectors.toList());
         default:
            return null;
      }
   }
}
