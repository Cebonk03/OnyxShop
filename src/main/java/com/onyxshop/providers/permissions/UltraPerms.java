package com.onyxshop.providers.permissions;

import me.TechsCode.UltraPermissions.UltraPermissions;
import me.TechsCode.UltraPermissions.UltraPermissionsAPI;
import me.TechsCode.UltraPermissions.storage.objects.Group;
import com.onyxshop.OnyxShop;
import com.onyxshop.providers.PermissionsProvider;

/**
 * Permissions provider bridging the UltraPermissions plugin API.
 *
 * Group names are resolved by scanning all groups for the requested permission;
 * this is a linear scan, so callers should cache the result.
 */
public class UltraPerms implements PermissionsProvider {
   private UltraPermissionsAPI api;

   public UltraPerms() {
   }

   @Override
   public void setup(OnyxShop plugin) {
      this.api = UltraPermissions.getAPI();
   }

   @Override
   public String getName() {
      return "UltraPermissions";
   }

   @Override
   public String getGroupName(String name) {
      for (Group group : this.api.getGroups()) {
         if (group.getPermissions().stream().anyMatch(node -> node.getKey().equalsIgnoreCase(name))) {
            return group.getName();
         }
      }

      return null;
   }
}
