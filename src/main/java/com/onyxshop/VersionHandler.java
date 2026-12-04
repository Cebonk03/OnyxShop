package com.onyxshop;

import java.util.List;
import java.util.Optional;
import com.onyxshop.files.Translatable;
import com.onyxshop.util.CommandType;
import com.onyxshop.util.PotionTypes;
import com.onyxshop.util.exceptions.ItemLoadException;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Version-specific NMS bridge with one implementation per supported server version, selected at
 * startup; all methods are called on the server thread. NBT methods either mutate the given item
 * stack or operate on a copy, as stated per method, and accessors return {@code null} when a key
 * is absent unless the method says otherwise.
 */
public interface VersionHandler {
   /**
    * Returns whether the item carries the given data component / NBT key.
    *
    * @param itemStack the item to inspect
    * @param nbtKey the component or custom key to look for
    */
   boolean hasData(ItemStack itemStack, String nbtKey);

   /**
    * Returns a new empty NMS variant list, used as a mutable lore holder by callers.
    */
   Object emptyList();

   /**
    * Stores a string inside the plugin's {@code ONYX} custom compound and returns the modified
    * copy of the item.
    */
   ItemStack setOnyxNbtString(ItemStack itemStack, String nbtKey, String nbtValue);

   /**
    * Reads a string from the plugin's {@code ONYX} custom compound, or {@code null} when absent.
    */
   String getOnyxNbtString(ItemStack itemStack, String nbtKey);

   /**
    * Stores an integer inside the plugin's {@code ONYX} custom compound and returns the modified
    * copy of the item.
    */
   ItemStack setOnyxNbtInt(ItemStack itemStack, String nbtKey, Integer nbtValue);

   /**
    * Reads an integer from the plugin's {@code ONYX} custom compound, or {@code null} when absent.
    */
   Integer getOnyxNbtInt(ItemStack itemStack, String nbtKey);

   /**
    * Stores a string directly in the item's {@code custom_data} component and returns the modified
    * copy of the item.
    */
   ItemStack setNBTString(ItemStack itemStack, String nbtKey, String nbtValue);

   /**
    * Reads a string from the item's {@code custom_data} component, or {@code null} when absent.
    */
   String getNBTString(ItemStack itemStack, String nbtKey);

   /**
    * Stores an integer directly in the item's {@code custom_data} component and returns the
    * modified copy of the item.
    */
   ItemStack setNBTInt(ItemStack itemStack, String nbtKey, Integer nbtValue);

   /**
    * Reads an integer from the item's {@code custom_data} component, or {@code null} when absent.
    */
   Integer getNBTInt(ItemStack itemStack, String nbtKey);

   /**
    * Serializes the item's data components to a string for use as an item identity fingerprint.
    *
    * @param itemStack the item to serialize
    * @param includeAllData when {@code true} every component is kept; when {@code false}
    *     cosmetic and volatile components (name, lore, enchantments, fireworks, recipes, trim,
    *     profile, the plugin's {@code ONYX} compound, ...) are stripped first
    * @return the serialized data, or {@code null} when the item has no data
    */
   String getNBTDataAsString(ItemStack itemStack, boolean includeAllData);

   /**
    * Converts chat JSON into the NBT/component string representation used to store names and lore.
    */
   String toNBT(String chatJson);

   /**
    * Stores the editor slot index in the plugin's {@code ONYX} compound and returns the modified
    * copy of the item.
    */
   ItemStack setIndex(ItemStack itemStack, Integer slotIndex);

   /**
    * Returns the first lore line of the item as a plain string. Only the first line is read.
    */
   String getLoreAsNBT(ItemStack itemStack);

   /**
    * Returns the item's NMS lore list. The returned list is a component list suitable for
    * {@link #applyNMSLore(ItemStack, Object)}; it is empty when the item has no lore.
    */
   Object getNMSLore(ItemStack itemStack);

   /**
    * Applies an NMS lore list and returns the modified copy of the item.
    *
    * @param itemStack the item to modify
    * @param loreList the NMS lore list, usually obtained from {@link #getNMSLore(ItemStack)}
    */
   ItemStack applyNMSLore(ItemStack itemStack, Object loreList);

   /**
    * Sets the custom display name and returns the modified copy of the item.
    */
   ItemStack setDisplayname(ItemStack itemStack, String displayNameNbt);

   /**
    * Replaces one line of an NMS lore list in place.
    *
    * @param loreList the mutable NMS lore list
    * @param lineJson the JSON text of the replacement line
    * @param lineIndex the zero-based line index
    */
   void setItemLore(Object loreList, String lineJson, int lineIndex);

   /**
    * Inserts one line into an NMS lore list at the given index.
    *
    * @param loreList the mutable NMS lore list
    * @param lineJson the JSON text of the line
    * @param lineIndex the zero-based insertion index
    */
   void addItemLore(Object loreList, String lineJson, int lineIndex);

   /**
    * Appends one line to an NMS lore list.
    *
    * @param loreList the mutable NMS lore list
    * @param lineJson the JSON text of the line
    */
   void addItemLore(Object loreList, String lineJson);

   /**
    * Returns the editor slot index stored on the item, or {@code -1} when absent.
    */
   Integer getIndex(ItemStack itemStack);

   /**
    * Stores the click action in the plugin's {@code ONYX} compound and returns the modified copy
    * of the item.
    */
   ItemStack setAction(ItemStack itemStack, String action);

   /**
    * Reads the click action from the plugin's {@code ONYX} compound, or {@code null} when absent.
    */
   String getAction(ItemStack itemStack);

   /**
    * Stores the editor option in the plugin's {@code ONYX} compound and returns the modified copy
    * of the item.
    */
   ItemStack setEditOption(ItemStack itemStack, String editOption);

   /**
    * Reads the editor option from the plugin's {@code ONYX} compound, or {@code null} when absent.
    */
   String getEditOption(ItemStack itemStack);

   /**
    * Returns a copy of the item tagged as a shop-admin item.
    */
   ItemStack getShopAdminItem(ItemStack itemStack);

   /**
    * Returns whether the item is tagged as a shop-admin item.
    */
   boolean isShopAdminItem(ItemStack itemStack);

   /**
    * Parses the given NBT/component payload and applies it to a copy of the item.
    *
    * @param itemStack the item to modify
    * @param itemId the serialized NBT/component data
    * @param stripDisplay when {@code true}, removes the legacy {@code display} compound from the
    *     payload before applying it, so the item's existing name/lore is preserved
    * @return the modified copy, or {@code null} when the payload yields nothing to apply
    * @throws ItemLoadException when the payload cannot be parsed
    */
   ItemStack addNBTtag(ItemStack itemStack, String itemId, boolean stripDisplay) throws ItemLoadException;

   /**
    * Appends command entries to the item's buy/sell command list. A leading {@code /} is removed.
    *
    * @param itemStack the item to modify
    * @param commands the commands to append
    * @param commandType which command list to append to
    * @return the modified copy of the item
    */
   ItemStack addNBTCommands(ItemStack itemStack, List<String> commands, CommandType commandType);

   /**
    * Returns whether the item has a non-empty buy or sell command list.
    */
   boolean hasNBTCommand(ItemStack itemStack);

   /**
    * Returns the item's commands for the given list, or an empty list when none are stored.
    */
   List<String> getNBTCommands(ItemStack itemStack, CommandType commandType);

   /**
    * Returns a copy of the item with the "disabled back button" marker set.
    */
   ItemStack setDisabledBackButton(ItemStack itemStack);

   /**
    * Returns whether the item is marked to hide its back button.
    */
   boolean isDisabledBackButton(ItemStack itemStack);

   /**
    * Returns the buy price stored on the item.
    */
   double getBuyPrice(ItemStack itemStack);

   /**
    * Returns the sell price stored on the item.
    */
   double getSellPrice(ItemStack itemStack);

   /**
    * Stores the item's buy and sell prices in the plugin's {@code ONYX} compound and returns the
    * modified copy of the item.
    */
   ItemStack addNBTPrices(ItemStack itemStack, String shopItemId);

   /**
    * Stores a spawner entity type on the item and returns the modified copy of the item.
    */
   ItemStack setSpawnerType(ItemStack itemStack, String entityTypeName);

   /**
    * Stores the path of the file that defined the item and returns the modified copy of the item.
    */
   ItemStack setPathToItem(ItemStack itemStack, String path);

   /**
    * Returns a copy of the item tagged as having failed to load.
    */
   ItemStack setItemErrorToItem(ItemStack itemStack);

   /**
    * Applies a potion base type or custom effect to the item and returns the modified copy.
    */
   ItemStack setPotionType(ItemStack itemStack, PotionTypes potionTypes);

   /**
    * Returns the item's base potion type, or empty when it has none.
    */
   Optional<PotionTypes> getBasePotion(ItemStack itemStack);

   /**
    * Builds a spawn egg item for the given entity type.
    */
   ItemStack getSpawnerToGive(EntityType entityType);

   /**
    * Returns the file path stored on the item, or {@code null} when absent.
    */
   String getPathToItem(ItemStack itemStack);

   /**
    * Returns the item's load-error flag, or {@code false} when it was never set.
    */
   Boolean hasItemError(ItemStack itemStack);

   /**
    * Returns the spawner entity type stored on the item, or {@code null} when absent.
    */
   String getSpawnerType(ItemStack itemStack);

   /**
    * Returns the player's main-hand item.
    */
   ItemStack getItemInHand(Player player);

   /**
    * Returns the title of the given inventory.
    */
   String getTitle(Inventory inventory);

   /**
    * Compares two items for shop purposes, ignoring the given NBT keys.
    *
    * @param itemStack the first item
    * @param otherItemStack the second item
    * @param ignoredNbtKeys NBT keys to ignore during comparison
    */
   boolean isSimilar(ItemStack itemStack, ItemStack otherItemStack, List<String> ignoredNbtKeys);

   /**
    * Stores the GUI page marker on the item and returns the modified copy of the item.
    */
   ItemStack setPages(ItemStack itemStack, String pageMarker);

   /**
    * Reads the GUI page marker from the item, or {@code null} when absent.
    */
   String getPages(ItemStack itemStack);

   /**
    * Updates the title of the inventory the player currently has open.
    */
   void updateInventoryTitle(Player player, Translatable title);

   /**
    * NMS seam for opening an anvil-style text input window. Implemented per server version.
    */
   public interface AnvilGUI {
      /**
       * Creates a new anvil container for the player.
       *
       * @param player the viewer
       * @param inventoryTitle the inventory title (despite the historical name)
       */
      VersionHandler.AnvilGUI.AnvilContainer newAnvilContainer(Player player, String inventoryTitle);

      /**
       * Returns the next free container id for the player.
       *
       * @param player the viewer
       * @param container the anvil container to assign
       */
      int getNextContainerId(Player player, Object container);

      /**
       * Handles the server-side cleanup when the anvil window closes.
       */
      void handleInventoryCloseEvent(Player player);

      /**
       * Sends the packet that opens the anvil window.
       *
       * @param player the viewer
       * @param windowId the container id
       * @param inventoryTitle the inventory title
       */
      void sendPacketOpenWindow(Player player, int windowId, String inventoryTitle);

      /**
       * Sends the packet that closes a window.
       *
       * @param player the viewer
       * @param windowId the container id
       */
      void sendPacketCloseWindow(Player player, int windowId);

      /**
       * Restores the player's active container to the default.
       */
      void setActiveContainerDefault(Player player);

      /**
       * Sets the player's active container.
       *
       * @param container the container to activate
       */
      void setActiveContainer(Player player, Object container);

      /**
       * Assigns the container's window id.
       *
       * @param container the container to update
       * @param windowId the window id
       */
      void setActiveContainerId(Object container, int windowId);

      /**
       * Registers a slot listener on the container so clicks are delivered.
       *
       * @param container the container
       */
      void addActiveContainerSlotListener(Object container, Player player);

      /**
       * Version-specific wrapper around the NMS anvil menu, exposing its Bukkit view.
       */
      public interface AnvilContainer {
         Inventory getBukkitInventory();
      }
   }
}
