package com.onyxshop.providers.spawners;

import de.dustplanet.util.SilkUtil;
import java.util.List;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.OnyxShop;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.SpawnerManager;
import com.onyxshop.providers.SpawnerProvider;
import com.onyxshop.util.NBTMaps;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

/**
 * Spawner provider bridging the SilkSpawners plugin.
 *
 * Maps entity types to SilkSpawners mob ids and applies them to spawner NBT while
 * preserving the shop's display name/lore. All item access happens on the server thread.
 */
public class SilkSpawnersHook implements SpawnerProvider {
   private final SilkUtil su;

   public SilkSpawnersHook(SilkUtil silkUtil) {
      this.su = silkUtil == null ? SilkUtil.hookIntoSilkSpanwers() : silkUtil;
   }

   @Override
   public String getProviderName() {
      return "SILKSPAWNERS";
   }

   @Override
   public ItemStack setSpawnedType(@Nullable ShopItem shopItem, ItemStack itemStack, EntityType entityType) throws ItemLoadException {
      String entityName = entityType.name();

      String mobId;
      try {
         mobId = (String)this.su.getDisplayNameToMobID().get(entityName);
      } catch (NullPointerException exception) {
         mobId = entityName;
      }

      if (mobId == null) {
         mobId = entityName;
      }

      ItemMeta itemMeta = itemStack.getItemMeta();
      if (!itemMeta.hasDisplayName()) {
         OnyxShop.getInstance().getMetaUtils().setDisplayName(itemMeta, SpawnerManager.getDefaultName(entityType));
      }

      itemStack.setItemMeta(itemMeta);
      return this.su.nmsProvider.setNBTEntityID(itemStack, mobId);
   }

   @Override
   public boolean isShopSpawner(ItemStack candidateItem, ItemStack shopSpawnerItem, List<String> ignoredTags) {
      List tagsToIgnore = NBTMaps.getTags(false, "display::Name");
      tagsToIgnore.addAll(ignoredTags);
      return OnyxShop.getInstance().isSimilar(candidateItem, shopSpawnerItem, tagsToIgnore);
   }

   @Override
   public Double getSpawnerSellPrice(ItemStack itemStack, double price) {
      return price;
   }

   @Override
   public String getSpawnedType(ItemStack itemStack) {
      ItemMeta itemMeta = itemStack.getItemMeta();
      BlockStateMeta blockStateMeta = (BlockStateMeta)itemMeta;
      CreatureSpawner creatureSpawner = (CreatureSpawner)blockStateMeta.getBlockState();
      return creatureSpawner.getSpawnedType().name();
   }
}
