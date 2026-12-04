package com.onyxshop.util;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.entity.Player;

/**
 * Cache key for permission lookups: player UUID, world name, and permission node.
 * Equality is world-sensitive, while the hash intentionally uses only the UUID
 * and node.
 */
public class PermissionHolder {
   final UUID uuid;
   final String world;
   final String permission;

   public PermissionHolder(Player player, String permission) {
      this.uuid = player.getUniqueId();
      this.world = player.getWorld().getName();
      this.permission = permission;
   }

   public UUID getOwner() {
      return this.uuid;
   }

   public String getWorld() {
      return this.world;
   }

   public String getPermission() {
      return this.permission;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         PermissionHolder permissionHolder = (PermissionHolder)other;
         return this.uuid.equals(permissionHolder.getOwner()) && this.permission.equals(permissionHolder.getPermission()) && this.world.equals(permissionHolder.getWorld());
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.uuid, this.permission);
   }
}
