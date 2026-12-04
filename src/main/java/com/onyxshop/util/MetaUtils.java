package com.onyxshop.util;

import java.util.List;
import java.util.Map;
import com.onyxshop.files.Translatable;
import com.onyxshop.objects.ShopItem;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Abstraction over item meta manipulation and player-facing messaging. Two
 * implementations exist ({@code PaperMeta} and {@code AdventureMeta}) when the
 * server supports components; both route through Adventure text.
 *
 * <p>Implementations are bound to the main/owning server thread: item-meta and
 * inventory calls must not be dispatched asynchronously. {@link #update()} must
 * be called after a reload to refresh cached prefixes.</p>
 */
public interface MetaUtils {
   void update();

   void send(Player player, Translatable message);

   /** Sends to a player, console sender, or other {@link org.bukkit.command.CommandSender}. */
   void send(Object recipient, Translatable message);

   void send(Translatable message);

   void sendLegacy(Player player, String playerName);

   /** Sends a legacy string to a player or other command sender. */
   void sendLegacy(Object recipient, String message);

   void sendLegacy(String message);

   /**
    * Announces a single-item shop transaction.
    *
    * @param itemAmount number of items involved in the transaction
    * @param price total currency amount
    * @param fromCommand true when triggered from a command (uses the command
    *     confirmation template instead of the interactive-GUI one)
    */
   void sendTransactionMessage(Player player, int itemAmount, double price, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand);

   /** Announces a single-item transaction whose cost is split across currencies. */
   void sendTransactionMessage(Player player, int itemAmount, Map<EcoType, Double> prices, ShopItem shopItem, Transaction.Mode mode, Transaction.Type type, boolean fromCommand);

   /** Announces a multi-item transaction with per-shop-item counts and per-currency prices. */
   void sendTransactionMessage(Player player, int itemAmount, Map<EcoType, Double> prices, Map<ShopItem, Integer> items, Transaction.Type type);

   Inventory createInventory(InventoryHolder holder, int size, Translatable title);

   void setRawDisplayName(ItemMeta itemMeta, String name);

   void setDisplayName(ItemMeta itemMeta, Translatable displayName);

   String getRawDisplayName(ItemMeta itemMeta);

   Translatable getDisplayName(ItemMeta itemMeta);

   String getRawItemName(ItemMeta itemMeta);

   void setRawLore(ItemMeta itemMeta, List<String> loreLines);

   void setLore(ItemMeta itemMeta, List<Translatable> lore);

   void addLore(ItemMeta itemMeta, Translatable line);

   List<String> getRawLore(ItemMeta itemMeta);

   List<Translatable> getLore(ItemMeta itemMeta);

   void broadcast(Translatable message);

   void logDevDebugMessage(Translatable message);

   void logPlayerTransaction(Translatable message);

   void logPlayerTransaction(String playerName);

   void infoMessage(Translatable message);

   void logDebugMessage(Translatable message);

   void warnMessage(Translatable message);

   void errorMessage(Translatable message);

   void infoLegacyMessage(String message);

   void logLegacyDebugMessage(String message);

   void warnLegacyMessage(String message);

   void errorLegacyMessage(String message);

   void infoMessage(Object recipient, Translatable message);

   void warnMessage(Object recipient, Translatable message);

   void errorMessage(Object recipient, Translatable message);

   void infoLegacyMessage(Object recipient, String message);

   void infoLegacyMessageWithoutPrefix(Object recipient, String message);

   void warnLegacyMessage(Object recipient, String message);

   void errorLegacyMessage(Object recipient, String message);
}
