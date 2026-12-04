package com.onyxshop.util;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Short-lived cache in front of Bukkit permission checks. Entries expire 10
 * seconds after being written, so permission changes are picked up without a
 * cache flush and repeated checks in one tick stay cheap.
 *
 * <p>Keys are {@link PermissionHolder} (player UUID + world + node), so a world
 * change invalidates the lookup implicitly. A cache failure falls back to the
 * live permission check.</p>
 */
public class PermissionsCache {
   private static final LoadingCache<PermissionHolder, Boolean> PERMISSIONS_CACHE = CacheBuilder.newBuilder()
      .expireAfterWrite(10L, TimeUnit.SECONDS)
      .build(new CacheLoader<PermissionHolder, Boolean>() {
         public Boolean load(PermissionHolder permissionHolder) {
            Player player = Bukkit.getPlayer(permissionHolder.getOwner());
            return player != null && player.hasPermission(permissionHolder.getPermission());
         }
      });

   public PermissionsCache() {
   }

   public static boolean hasPermission(Player player, String permission) {
      try {
         return (Boolean)PERMISSIONS_CACHE.get(new PermissionHolder(player, permission));
      } catch (ExecutionException exception) {
         return player.hasPermission(permission);
      }
   }

   /** Non-player senders always pass; players go through the cache. */
   public static boolean hasPermission(CommandSender sender, String permission) {
      try {
         return !(sender instanceof Player) || (Boolean)PERMISSIONS_CACHE.get(new PermissionHolder((Player)sender, permission));
      } catch (ExecutionException exception) {
         return sender.hasPermission(permission);
      }
   }

   /** Variant accepting an untyped sender; non-player values always pass. */
   public static boolean hasPermission(Object recipient, String permission) {
      try {
         return !(recipient instanceof Player) || (Boolean)PERMISSIONS_CACHE.get(new PermissionHolder((Player)recipient, permission));
      } catch (ExecutionException exception) {
         return ((CommandSender)recipient).hasPermission(permission);
      }
   }
}
