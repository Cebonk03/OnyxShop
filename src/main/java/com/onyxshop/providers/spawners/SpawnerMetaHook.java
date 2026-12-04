package com.onyxshop.providers.spawners;

import java.util.List;
import mc.rellox.spawnermeta.api.spawner.IVirtual;
import mc.rellox.spawnermeta.spawner.type.SpawnerType;
import mc.rellox.spawnermeta.utility.DataManager;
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
 * Spawner provider bridging the SpawnerMeta plugin.
 *
 * Builds spawner items through SpawnerMeta's data manager while preserving the
 * shop's display name/lore. All item access happens on the server thread.
 */
public class SpawnerMetaHook implements SpawnerProvider {
   public SpawnerMetaHook() {
   }

   @Override
   public String getProviderName() {
      return "SPAWNERMETA";
   }

   @Override
   public ItemStack setSpawnedType(@Nullable ShopItem shopItem, ItemStack itemStack, EntityType entityType) throws ItemLoadException {
      SpawnerType spawnerType = SpawnerType.of(entityType);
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

      itemStack = DataManager.getSpawner(spawnerType, 1);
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
      IVirtual iVirtual = IVirtual.of(itemStack);
      return iVirtual == null ? null : iVirtual.getType().entity().name();
   }
}
