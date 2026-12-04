package com.onyxshop.util;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ScheduleCache;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.DisplayItem;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.PlaceholderAPIHook;
import com.onyxshop.providers.UserManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Executes the commands attached to shop items and click actions. Commands may
 * be plain, player-scoped ({@code p:}), op-scoped ({@code o:}), or carry a
 * {@code <ticks>::} prefix for delayed execution. Placeholders and price/quantity
 * tokens are substituted before dispatch.
 *
 * <p>Scheduling goes through the plugin's platform scheduler so delayed commands
 * run on the correct region/thread. Console commands are always dispatched from
 * the console sender; op-scoped commands temporarily grant and revoke operator.</p>
 */
public class CommandHelper {
   private static OnyxShop plugin;

   public CommandHelper(OnyxShop plugin) {
      CommandHelper.plugin = plugin;
   }

   public static void executeCommandItem(ShopItem shopItem, Player player, CommandType commandType, Map<EcoType, Double> map, int quantity) {
      executeCommandItem(
         shopItem,
         player,
         commandType,
         !shopItem.isABuyPricing() && !shopItem.isASellPricing()
            ? map.values().toArray()[0].toString()
            : plugin.formatPrices(
               null, map, commandType == CommandType.BUY && shopItem.getABuyPrice().isAll() || commandType == CommandType.SELL && shopItem.getASellPrice().isAll()
            ),
         quantity
      );
   }

   public static void executeCommandItem(ShopItem shopItem, Player player, CommandType commandType, String command, int quantity) {
      Iterator iterator = plugin.versionHandler.getNBTCommands(shopItem.getShopItem(), commandType).iterator();

      while (true) {
         String itemId;
         while (true) {
            if (!iterator.hasNext()) {
               return;
            }

            itemId = (String)iterator.next();
            itemId = fixCommand(itemId);
            if (!itemId.contains("::")) {
               break;
            }

            try {
               long delayTicks = Long.parseLong(itemId.split("::")[0]);
               executeDelayedCommand(shopItem, player, getCommand(itemId.split("::")[1], shopItem, quantity, command), delayTicks);
               plugin.getDelayedCommandProvider().addDelayedCommand(itemId.split("::")[1], delayTicks / 20L * 1000L, shopItem, player, command, quantity);
            } catch (NumberFormatException exception) {
               break;
            }
         }

         executeDelayedCommand(shopItem, player, getCommand(itemId, shopItem, quantity, command), 1L);
      }
   }

   public static void executeCommandItem(DisplayItem displayItem, Player player, CommandType commandType) {
      Iterator iterator = plugin.versionHandler.getNBTCommands(displayItem.getShopItem(), commandType).iterator();

      while (true) {
         String command;
         while (true) {
            if (!iterator.hasNext()) {
               return;
            }

            command = (String)iterator.next();
            command = fixCommand(command);
            if (!command.contains("::")) {
               break;
            }

            try {
               long delayTicks = Long.parseLong(command.split("::")[0]);
               executeDelayedCommand(displayItem, player, displayItem instanceof ShopItem ? getCommand(command.split("::")[1], (ShopItem)displayItem) : command.split("::")[1], delayTicks);
               plugin.getDelayedCommandProvider().addDelayedCommand(command.split("::")[1], delayTicks / 20L * 1000L, displayItem, player);
            } catch (NumberFormatException exception) {
               break;
            }
         }

         executeDelayedCommand(displayItem, player, displayItem instanceof ShopItem ? getCommand(command, (ShopItem)displayItem) : command, 1L);
      }
   }

   public static void executeClickCommands(List<String> commands, Player player) {
      Iterator iterator = commands.iterator();

      while (true) {
         String command;
         while (true) {
            if (!iterator.hasNext()) {
               return;
            }

            command = (String)iterator.next();
            if (!command.contains("::")) {
               break;
            }

            try {
               long delayTicks = Long.parseLong(command.split("::")[0]);
               executeDelayedCommand(null, player, command.split("::")[1], delayTicks);
               plugin.getDelayedCommandProvider().addDelayedCommand(command.split("::")[1], delayTicks / 20L * 1000L, null, player);
            } catch (NumberFormatException exception) {
               break;
            }
         }

         executeDelayedCommand(null, player, command, 1L);
      }
   }

   public static void executeCommand(DisplayItem displayItem, Player player, String command) {
      command = command.replace("%player%", player.getName()).replace("%uuid%", player.getUniqueId().toString());
      if (command.startsWith("/")) {
         command = command.substring(1);
      } else if (command.charAt(2) == '/') {
         command = command.replaceFirst("/", "");
      }

      command = PlaceholderAPIHook.translate(player, command);
      if (displayItem != null) {
         SendMessage.logDebugMessage("Executing command '" + command + "' from command item " + displayItem.getItemPath());
      } else {
         SendMessage.logDebugMessage("Executing command item with command '" + command + "'");
      }

      UserManager.getUser(player).setOpenNewGUI(true);
      if (command.startsWith("p:")) {
         String resolvedCommand = command.substring(2);
         executeCommand(() -> Bukkit.dispatchCommand(player, resolvedCommand), player);
      } else if (command.startsWith("o:")) {
         String resolvedCommand = command.substring(2);
         executeCommand(() -> {
            boolean isOp = player.isOp();
            if (!isOp) {
               try {
                  player.setOp(true);
                  Bukkit.dispatchCommand(player, resolvedCommand);
               } finally {
                  player.setOp(false);
               }
            } else {
               Bukkit.dispatchCommand(player, resolvedCommand);
            }
         }, player);
      } else {
         String resolvedCommand = command;
         executeCommand(() -> Bukkit.dispatchCommand(Bukkit.getServer().getConsoleSender(), resolvedCommand), null);
      }
   }

   public static void executeDelayedCommand(ScheduleCache.DelayedCommand delayedCommand) {
      Map<String, String> args = delayedCommand.getArgs();
      DisplayItem displayItem = args.containsKey("item") ? plugin.getDisplayItem((String)args.get("item")) : null;
      int quantity = 1;

      try {
         quantity = Integer.parseInt(args.getOrDefault("amount", "1"));
      } catch (NumberFormatException exception) {
      }

      String command = displayItem != null
         ? (displayItem instanceof ShopItem ? getCommand(delayedCommand.getTask(), (ShopItem)displayItem, quantity, args.getOrDefault("price", "null")) : delayedCommand.getTask())
         : delayedCommand.getTask().replace("%quantity%", String.valueOf(quantity)).replace("%price%", args.getOrDefault("price", "null"));
      OfflinePlayer offlinePlayer = args.containsKey("uuid")
         ? Bukkit.getOfflinePlayer(UUID.fromString((String)args.get("uuid")))
         : (args.containsKey("player") ? Bukkit.getOfflinePlayer((String)args.get("player")) : null);
      command = PlaceholderAPIHook.translate(offlinePlayer, command);
      if (offlinePlayer != null && offlinePlayer.isOnline()) {
         executeCommand(displayItem, offlinePlayer.getPlayer(), command);
      } else if (!command.startsWith("p:") && !command.startsWith("o:")) {
         command = command.replace("%player%", offlinePlayer.getName()).replace("%uuid%", offlinePlayer.getUniqueId().toString());
         if (displayItem != null) {
            SendMessage.logDebugMessage("Executing cached delayed command '" + command + "' from command item " + displayItem.getItemPath());
         } else {
            SendMessage.logDebugMessage("Executing cached delayed command item with command '" + command + "'");
         }

         if (command.startsWith("/")) {
            command = command.substring(1);
         }

         String resolvedCommand = command;
         executeCommand(() -> Bukkit.dispatchCommand(Bukkit.getServer().getConsoleSender(), resolvedCommand), null);
      } else {
         SendMessage.errorMessage(
            "Failed to execute cached delayed command '" + command + "' as player '" + offlinePlayer.getName() + "' because the target is not online, skipping..."
         );
      }
   }

   private static void executeDelayedCommand(DisplayItem displayItem, Player player, String command, long delayTicks) {
      plugin.runTaskLater(() -> executeCommand(displayItem, player, command), delayTicks);
   }

   private static String getCommand(String command, ShopItem shopItem, int quantity, String priceText) {
      return getCommand(command, shopItem).replace("%quantity%", String.valueOf(quantity)).replace("%price%", priceText);
   }

   private static String getCommand(String command, ShopItem shopItem) {
      return command.replace("%buyPrice%", String.valueOf(shopItem.isABuyPricing() ? shopItem.getABuyPrice().getBuyPrices() : shopItem.getBuyPrice()))
         .replace("%sellPrice%", String.valueOf(shopItem.isASellPricing() ? shopItem.getASellPrice().getSellPrices() : shopItem.getSellPrice()));
   }

   private static String fixCommand(String command) {
      return command.startsWith("\"") && command.endsWith("\"")
         ? command.substring(1, command.length() - 1)
         : (command.startsWith("'") && command.endsWith("'") ? command.substring(1, command.length() - 1) : command);
   }

   private static void executeCommand(Runnable task, Player player) {
      if (ServerInfo.isFolia()) {
         if (player != null) {
            plugin.runTaskFor(task, player);
         } else {
            plugin.runTask(task);
         }
      } else {
         task.run();
      }
   }
}
