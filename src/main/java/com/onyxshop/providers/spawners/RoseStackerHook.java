package com.onyxshop.providers.spawners;

import dev.rosewood.rosestacker.utils.ItemUtils;
import java.util.List;
import com.onyxshop.util.exceptions.ItemLoadException;
import com.onyxshop.OnyxShop;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.providers.SpawnerManager;
import com.onyxshop.providers.SpawnerProvider;
import com.onyxshop.util.NBTMaps;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

/**
 * Spawner provider bridging the RoseStacker plugin.
 *
 * Rebuilds spawner items through RoseStacker and preserves the original display
 * name/lore. Stack size is stored in {@code StackSize} NBT and scales the sell price.
 */
public class RoseStackerHook implements SpawnerProvider {
   public RoseStackerHook() {
   }

   @Override
   public String getProviderName() {
      return "ROSESTACKER";
   }

   @Override
   public ItemStack setSpawnedType(@Nullable ShopItem shopItem, ItemStack itemStack, EntityType entityType) throws ItemLoadException {
      ItemMeta itemMeta = itemStack.getItemMeta();
      if (shopItem == null) {
         BlockStateMeta blockStateMeta = (BlockStateMeta)itemMeta;
         CreatureSpawner creatureSpawner = (CreatureSpawner)blockStateMeta.getBlockState();
         creatureSpawner.setSpawnedType(entityType);
         blockStateMeta.setBlockState(creatureSpawner);
      }

      String displayName = null;
      List lore = null;
      if (itemMeta.hasDisplayName()) {
         displayName = itemMeta.getDisplayName();
      }

      if (itemMeta.hasLore()) {
         lore = itemMeta.getLore();
      }

      ItemStack stackedSpawner = ItemUtils.getSpawnerAsStackedItemStack(entityType, 1);
      if (stackedSpawner != null && stackedSpawner.hasItemMeta()) {
         if (displayName == null && stackedSpawner.getItemMeta().hasDisplayName()) {
            itemMeta.setDisplayName(stackedSpawner.getItemMeta().getDisplayName());
         }

         if (lore == null && stackedSpawner.getItemMeta().hasLore()) {
            itemMeta.setLore(stackedSpawner.getItemMeta().getLore());
         }
      }

      if (!itemMeta.hasDisplayName()) {
         OnyxShop.getInstance().getMetaUtils().setDisplayName(itemMeta, SpawnerManager.getDefaultName(entityType));
      }

      itemMeta.addItemFlags(ItemFlag.values());
      itemStack.setItemMeta(itemMeta);
      return OnyxShop.getInstance().versionHandler.setNBTInt(itemStack, "StackSize", 1);
   }

   @Override
   public boolean isShopSpawner(ItemStack candidateItem, ItemStack shopSpawnerItem, List<String> ignoredTags) {
      List tagsToIgnore = NBTMaps.getTags(false, "StackSize", "EntityType", "display::Name", "HideFlags");
      tagsToIgnore.addAll(ignoredTags);
      return OnyxShop.getInstance().isSimilar(candidateItem, shopSpawnerItem, tagsToIgnore);
   }

   @Override
   public Double getSpawnerSellPrice(ItemStack itemStack, double price) {
      Integer nbtInt = OnyxShop.getInstance().versionHandler.getNBTInt(itemStack, NBTMaps.CUSTOM_DATA.getTag() + "StackSize");
      nbtInt = nbtInt == null ? 1 : nbtInt;
      return nbtInt.intValue() * price;
   }

   @Override
   public String getSpawnedType(ItemStack itemStack) {
      ItemMeta itemMeta = itemStack.getItemMeta();
      BlockStateMeta blockStateMeta = (BlockStateMeta)itemMeta;
      CreatureSpawner creatureSpawner = (CreatureSpawner)blockStateMeta.getBlockState();
      return creatureSpawner.getSpawnedType().name();
   }
}
