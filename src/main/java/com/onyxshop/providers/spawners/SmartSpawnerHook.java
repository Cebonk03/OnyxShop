package com.onyxshop.providers.spawners;

import github.nighter.smartspawner.SmartSpawner;
import github.nighter.smartspawner.api.SmartSpawnerAPI;
import java.util.List;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.OnyxShop;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.SpawnerManager;
import com.onyxshop.providers.SpawnerProvider;
import com.onyxshop.util.NBTMaps;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

/**
 * Spawner provider bridging the SmartSpawner plugin.
 *
 * Creates spawner items through SmartSpawner's API while preserving the shop's
 * display name/lore. All item access happens on the server thread.
 */
public class SmartSpawnerHook implements SpawnerProvider {
   private final SmartSpawnerAPI api = SmartSpawner.getInstance().getAPI();

   public SmartSpawnerHook() {
   }

   @Override
   public String getProviderName() {
      return "SMART_SPAWNER";
   }

   @Override
   public ItemStack setSpawnedType(@Nullable ShopItem shopItem, ItemStack itemStack, EntityType entityType) throws ItemLoadException {
      String displayName = null;
      List lore = null;
      if (itemStack.hasItemMeta()) {
         ItemMeta itemMeta = itemStack.getItemMeta();
         if (itemMeta.hasDisplayName()) {
            displayName = itemMeta.getDisplayName();
         }

         if (itemMeta.hasLore()) {
            lore = itemMeta.getLore();
         }
      }

      itemStack = this.api.createSpawnerItem(entityType);
      if (itemStack.hasItemMeta()) {
         ItemMeta itemMeta = itemStack.getItemMeta();
         if (displayName != null) {
            itemMeta.setDisplayName(displayName);
         }

         if (!itemMeta.hasDisplayName()) {
            OnyxShop.getInstance().getMetaUtils().setDisplayName(itemMeta, SpawnerManager.getDefaultName(entityType));
         }

         if (lore != null) {
            itemMeta.setLore(lore);
         }

         itemStack.setItemMeta(itemMeta);
      }

      return itemStack;
   }

   @Override
   public boolean isShopSpawner(ItemStack candidateItem, ItemStack shopSpawnerItem, List<String> ignoredTags) {
      List tagsToIgnore = NBTMaps.getTags(false, "display::Lore", "display::Name", "HideFlags");
      tagsToIgnore.addAll(ignoredTags);
      return OnyxShop.getInstance().isSimilar(candidateItem, shopSpawnerItem, tagsToIgnore);
   }

   @Override
   public Double getSpawnerSellPrice(ItemStack itemStack, double price) {
      return price;
   }

   @Override
   public String getSpawnedType(ItemStack itemStack) {
      return this.api.getSpawnerEntityType(itemStack).name();
   }
}
