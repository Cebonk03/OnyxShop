package com.onyxshop.objects.stands;

import java.util.Objects;

/**
* Per-stand settings parsed from the serialized settings string. Mutable: {@link #toggleHologram()}
* flips the hologram flag and is called from the stand-management GUI.
*/
public final class StandSettings {
   private boolean hologram = true;

   public StandSettings(String serializedSettings) {
      if (serializedSettings != null) {
         String[] values = serializedSettings.split("\\|");
         this.hologram = values[0].equals("1");
      }
   }

   public StandSettings() {
   }

   public boolean isHologram() {
      return this.hologram;
   }

   public void toggleHologram() {
      this.hologram = !this.hologram;
   }

   @Override
   public String toString() {
      StringBuilder builder = new StringBuilder();
      builder.append(this.hologram ? 1 : 0).append("|");
      return builder.toString();
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      } else if (other != null && this.getClass() == other.getClass()) {
         StandSettings standSettings = (StandSettings)other;
         return this.hologram == standSettings.hologram;
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hashCode(this.hologram);
   }
}
