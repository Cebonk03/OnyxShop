package com.onyxshop.util;

import java.util.Objects;
import com.onyxshop.files.Lang;
import com.onyxshop.objects.stands.StandLoc;
import com.onyxshop.util.exceptions.LocationLoadException;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;

/**
 * Immutable block location (world name plus integer x/z and double y). Parses and
 * formats the {@code world:x:y:z} representation used by shop-stand config, and
 * converts to/from Bukkit locations.
 */
public class SimpleLocation {
   public final String world;
   public final int x;
   public final double y;
   public final int z;

   public SimpleLocation(String serializedLocation, int id) throws LocationLoadException {
      String[] parts = serializedLocation.split(":");
      if (Bukkit.getWorld(parts[0]) != null) {
         this.world = parts[0];

         try {
            this.x = Integer.parseInt(parts[1]);
            this.y = Double.parseDouble(parts[2]);
            this.z = Integer.parseInt(parts[3]);
         } catch (ArrayIndexOutOfBoundsException | NumberFormatException exception) {
            throw new LocationLoadException(
               Lang.INVALID_SHOP_STAND_FORMAT
                  .get()
                  .getLegacy()
                  .replace("%pos_x%", String.valueOf(parts[1]))
                  .replace("%pos_y%", String.valueOf(parts[2]))
                  .replace("%pos_z%", String.valueOf(parts[3]))
                  .replace("%id%", String.valueOf(id))
            );
         }
      } else {
         throw new LocationLoadException(Lang.INVALID_SHOP_STAND_WORLD.get().getLegacy().replace("%world%", parts[0]).replace("%id%", String.valueOf(id)));
      }
   }

   public SimpleLocation(Block block) {
      this.world = block.getLocation().getWorld().getName();
      this.x = block.getLocation().getBlockX();
      this.y = XMaterial.getBlockY(block);
      this.z = block.getLocation().getBlockZ();
   }

   public SimpleLocation(Location location) {
      this.world = location.getWorld().getName();
      this.x = location.getBlockX();
      this.y = location.getY();
      this.z = location.getBlockZ();
   }

   public Location toBukkit() {
      return new Location(Bukkit.getWorld(this.world), this.x, this.y, this.z);
   }

   /** Returns the {@code world:x:y:z} form used in config files. */
   public String getSimple() {
      return this.world + ":" + this.x + ":" + this.y + ":" + this.z;
   }

   @Override
   public String toString() {
      return Lang.SHOP_STAND_LOCATION_FORMAT
         .get()
         .getLegacy()
         .replace("%world%", this.world)
         .replace("%pos_x%", String.valueOf(this.x))
         .replace("%pos_y%", String.valueOf(this.y))
         .replace("%pos_z%", String.valueOf(this.z));
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (!(other instanceof StandLoc)) {
         return false;
      } else {
         StandLoc standLoc = (StandLoc)other;
         return this.world.equals(standLoc.world) && this.x == standLoc.x && this.y == standLoc.y && this.z == standLoc.z;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.world, this.x, this.y, this.z);
   }
}
