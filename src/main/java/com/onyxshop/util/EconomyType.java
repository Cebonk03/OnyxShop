package com.onyxshop.util;

import com.onyxshop.methodes.SendMessage;

/**
 * Supported economy providers and parsing of the {@code provider[:currency]}
 * strings used in configs. Each entry maps a display name to the runtime provider
 * implementation.
 */
public enum EconomyType {
   EXP("EXP"),
   ITEM("Item"),
   VAULT("Vault"),
   VAULTUNLOCKED("VaultUnlocked"),
   LEVELS("Levels"),
   ECOBITS("EcoBits"),
   EXCELLENT_ECONOMY("Excellent Economy"),
   PLAYER_POINTS("PlayerPoints"),
   GEMS_ECONOMY("GemsEconomy"),
   ULTRA_ECONOMY("UltraEconomy"),
   VOTING_PLUGIN("VotingPlugin"),
   ZESSENTIALS("zEssentials"),
   EXTERNAL("EXTERNAL");

   final String name;

   private EconomyType(String type) {
      this.name = type;
   }

   public String getName() {
      return this.name;
   }

   /**
    * Parses a config economy string. The provider key is case-insensitive; after
    * the first colon an optional currency name is passed through.
    *
    * @return the resolved economy identity, or null for unknown/missing keys
    */
   public static EcoType getFromString(String economyName) {
      if (economyName == null) {
         return null;
      } else {
         String providerKey = economyName.split(":")[0].toUpperCase();
         EcoType ecoType;
         switch (providerKey) {
            case "EXP":
               ecoType = new EcoType(EXP);
               break;
            case "ITEM":
               try {
                  ecoType = new EcoType(ITEM, economyName.replaceFirst("ITEM:", ""));
               } catch (ArrayIndexOutOfBoundsException exception) {
                  SendMessage.warnMessage(
                     "Invalid format for item economy '" + economyName + "', should be 'ITEM:material:<item>'. Using default item: GOLD_NUGGET..."
                  );
                  ecoType = new EcoType(ITEM, "GOLD_INGOT");
               }
               break;
            case "PLAYER_POINTS":
               ecoType = new EcoType(PLAYER_POINTS);
               break;
            case "LEVELS":
               ecoType = new EcoType(LEVELS);
               break;
            case "VAULT":
               ecoType = new EcoType(VAULT);
               break;
            case "VAULTUNLOCKED":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(VAULTUNLOCKED, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(VAULTUNLOCKED);
               }
               break;
            case "ECOBITS":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(ECOBITS, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(ECOBITS);
               }
               break;
            case "EXCELLENT_ECONOMY":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(EXCELLENT_ECONOMY, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(EXCELLENT_ECONOMY);
               }
               break;
            case "GEMS_ECONOMY":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(GEMS_ECONOMY, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(GEMS_ECONOMY);
               }
               break;
            case "ULTRA_ECONOMY":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(ULTRA_ECONOMY, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(ULTRA_ECONOMY);
               }
               break;
            case "VOTING_PLUGIN":
               ecoType = new EcoType(VOTING_PLUGIN);
               break;
            case "ZESSENTIALS":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(ZESSENTIALS, economyName.split(":")[1]);
               } else {
                  ecoType = new EcoType(ZESSENTIALS);
               }
               break;
            case "EXTERNAL":
               if (economyName.contains(":")) {
                  ecoType = new EcoType(EXTERNAL, economyName.split(":", 2)[1]);
               } else {
                  ecoType = null;
               }
               break;
            default:
               ecoType = null;
         }

         return ecoType;
      }
   }
}
