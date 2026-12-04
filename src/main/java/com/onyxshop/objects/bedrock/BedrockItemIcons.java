package com.onyxshop.objects.bedrock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.MalformedURLException;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.NBTMaps;
import com.onyxshop.util.ServerInfo;
import com.onyxshop.util.XMaterial;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.geyser.api.GeyserApi;

/**
* Maps Bukkit materials to Bedrock runtime item ids and texture paths, loading the cached
* item-state JSON once. Static state is initialized on enable and only read afterwards.
*/
public class BedrockItemIcons {
   private static final String GEYSER_ITEM_STATES = "https://raw.githubusercontent.com/GeyserMC/Geyser/master/core/src/main/resources/bedrock/runtime_item_states.%version%.json";
   private static final String GEYSER_BEDROCK_CONTENTS = "https://api.github.com/repos/GeyserMC/Geyser/contents/core/src/main/resources/bedrock?ref=master";
   private static final String GEYSER_MAPPINGS = "https://raw.githubusercontent.com/GeyserMC/mappings/master/items.json";
   private static final String VANILLA_ITEM_TEXTURES = "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/textures/item_texture.json";
   private static final String VANILLA_TERRAIN_TEXTURES = "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/textures/terrain_texture.json";
   private static final String VANILLA_BLOCKS = "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/blocks.json";
   private static final String ITEM_STATES_PREFIX = "runtime_item_states.";
   private static final int ENCHANTED_OFFSET = 32768;
   private static volatile Map<XMaterial, Integer> ITEM_IDS = new ConcurrentHashMap<>();
   private static volatile Map<XMaterial, String> ITEM_TEXTURE_PATHS = new ConcurrentHashMap<>();
   private static OnyxShop plugin;
   private static File cacheDir;
   private static long cacheExpiryHours;
   private static boolean forceUpdate;
   private static String configPaletteVersion;
   private static boolean gridForms;

   public BedrockItemIcons() {
   }

   public static void init(OnyxShop plugin) {
      BedrockItemIcons.plugin = plugin;
      if (ConfigManager.getConfig().getBoolean("bedrock-forms.enable", true)) {
         cacheDir = new File(plugin.getDataFolder(), "cache");
         cacheExpiryHours = ConfigManager.getConfig().getLong("bedrock-forms.item-ids.cache", 48L);
         forceUpdate = ConfigManager.getConfig().getBoolean("bedrock-forms.item-ids.force-update", false);
         configPaletteVersion = ConfigManager.getConfig().getString("bedrock-forms.item-ids.geyser-palette-version", "").trim();
         gridForms = ConfigManager.getConfig().getBoolean("bedrock-forms.use-grid-forms", false);
         plugin.runKillableTask(BedrockItemIcons::load);
      }
   }

   private static void load() {
      try {
         if (gridForms) {
            loadGridIds();
         } else {
            loadVanillaTexturePaths();
         }

         if (forceUpdate) {
            disableForceUpdate();
         }
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to load bedrock item icons (" + exception.getMessage() + ")");
      }
   }

   private static void disableForceUpdate() {
      OnyxShop.getInstance().runTask(() -> {
         ConfigManager.getConfig().set("bedrock-forms.item-ids.force-update", false);
         ConfigManager.saveConfig();
      });
   }

   private static void loadGridIds() throws IOException {
      JsonElement jsonElement = loadItemStatesFromGeyser();
      if (jsonElement == null) {
         String paletteVersion = configPaletteVersion.isEmpty() ? fetchLatestPaletteVersion() : configPaletteVersion;
         if (paletteVersion == null) {
            SendMessage.errorMessage("Could not determine the latest Geyser item palette, icons for bedrock items in grid forms will not load!");
            return;
         }

         jsonElement = downloadItemStates(paletteVersion);
      }

      HashMap materialToId = new HashMap();

      for (JsonElement materialElement : jsonElement.getAsJsonArray()) {
         JsonObject jsonObject = materialElement.getAsJsonObject();
         materialToId.put(getValue(jsonObject.get("name").getAsString()), jsonObject.get("id").getAsInt());
      }

      ConcurrentHashMap gridItemIds = new ConcurrentHashMap();

      for (Entry entry : loadJson(
            cacheDir, "geyser-items.json", "https://raw.githubusercontent.com/GeyserMC/mappings/master/items.json", cacheExpiryHours, forceUpdate
         )
         .getAsJsonObject()
         .entrySet()) {
         JsonObject jsonObject = ((JsonElement)entry.getValue()).getAsJsonObject();
         String materialName = getValue(jsonObject.get("bedrock_identifier").getAsString());
         Integer runtimeItemId = (Integer)materialToId.get(materialName);
         if (runtimeItemId != null) {
            XMaterial xMaterial = XMaterial.matchXMaterial(getValue((String)entry.getKey())).orElse(null);
            if (xMaterial != null) {
               int bedrockData = jsonObject.has("bedrock_data") ? jsonObject.get("bedrock_data").getAsInt() : 0;
               gridItemIds.put(xMaterial, runtimeItemId * 65536 + bedrockData);
            }
         }
      }

      ITEM_IDS = gridItemIds;
      SendMessage.infoMessage("Loaded " + gridItemIds.size() + " bedrock item ids for grid form icons");
   }

   private static void loadVanillaTexturePaths() throws IOException {
      HashMap<String, JsonElement> map = new HashMap<>();
      HashMap pathByName = new HashMap();
      HashMap pathByBlockName = new HashMap();

      try {
         JsonObject jsonObject = loadJson(
               cacheDir,
               "item_texture.json",
               "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/textures/item_texture.json",
               cacheExpiryHours,
               forceUpdate
            )
            .getAsJsonObject()
            .getAsJsonObject("texture_data");
         if (jsonObject != null) {
            for (Entry entry : jsonObject.entrySet()) {
               map.put((String)entry.getKey(), ((JsonElement)entry.getValue()).getAsJsonObject().get("textures"));
            }
         }

         JsonObject terrainTextures = loadJson(
               cacheDir,
               "terrain_texture.json",
               "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/textures/terrain_texture.json",
               cacheExpiryHours,
               forceUpdate
            )
            .getAsJsonObject()
            .getAsJsonObject("texture_data");
         if (terrainTextures != null) {
            for (Entry entry : terrainTextures.entrySet()) {
               map.put((String)entry.getKey(), ((JsonElement)entry.getValue()).getAsJsonObject().get("textures"));
            }
         }

         for (Entry entry : map.entrySet()) {
            for (String texturePath : getTexturePaths((JsonElement)entry.getValue())) {
               String textureName = texturePath.substring(texturePath.lastIndexOf(47) + 1);
               pathByName.putIfAbsent(textureName, texturePath);
            }
         }

         JsonObject blockTextures = loadJson(
               cacheDir,
               "blocks.json",
               "https://raw.githubusercontent.com/Mojang/bedrock-samples/main/resource_pack/blocks.json",
               cacheExpiryHours,
               forceUpdate
            )
            .getAsJsonObject();

         for (Entry entry : blockTextures.entrySet()) {
            if (((JsonElement)entry.getValue()).isJsonObject()) {
               JsonElement jsonElement = ((JsonElement)entry.getValue()).getAsJsonObject().get("textures");
               if (jsonElement != null && jsonElement.isJsonPrimitive()) {
                  pathByBlockName.put((String)entry.getKey(), jsonElement.getAsString());
               }
            }
         }
      } catch (Exception exception) {
         SendMessage.warnMessage("Failed to load vanilla item textures (" + exception.getMessage() + "), icons for bedrock items in vanilla forms will not load!");
      }

      ConcurrentHashMap itemIds = new ConcurrentHashMap();

      for (Entry entry : loadJson(
            cacheDir, "geyser-items.json", "https://raw.githubusercontent.com/GeyserMC/mappings/master/items.json", cacheExpiryHours, forceUpdate
         )
         .getAsJsonObject()
         .entrySet()) {
         JsonObject jsonObject = ((JsonElement)entry.getValue()).getAsJsonObject();
         XMaterial xMaterial = XMaterial.matchXMaterial(getValue((String)entry.getKey())).orElse(null);
         if (xMaterial != null) {
            String bedrockIdentifier = getValue(jsonObject.get("bedrock_identifier").getAsString());
            int bedrockData = jsonObject.has("bedrock_data") ? jsonObject.get("bedrock_data").getAsInt() : 0;

            try {
               String arrayTexturePath = getArrayTexturePath(map, pathByName, pathByBlockName, bedrockIdentifier, bedrockData);
               if (arrayTexturePath != null) {
                  itemIds.put(xMaterial, arrayTexturePath);
               }
            } catch (Exception exception) {
               SendMessage.warnMessage("Failed to resolve vanilla form texture for '" + bedrockIdentifier + "' (" + exception.getMessage() + "), it will show no icon");
            }
         }
      }

      ITEM_TEXTURE_PATHS = itemIds;
      SendMessage.infoMessage("Loaded " + itemIds.size() + " texture paths for form icons");
   }

   private static List<String> getTexturePaths(JsonElement jsonElement) {
      if (!jsonElement.isJsonArray()) {
         String texturePath = getTexturePath(jsonElement);
         return texturePath == null ? Collections.emptyList() : Collections.singletonList(texturePath);
      } else {
         ArrayList texturePaths = new ArrayList();

         for (JsonElement textureElement : jsonElement.getAsJsonArray()) {
            String texturePath = getTexturePath(textureElement);
            if (texturePath != null) {
               texturePaths.add(texturePath);
            }
         }

         return texturePaths;
      }
   }

   private static String getTexturePath(JsonElement jsonElement) {
      if (jsonElement.isJsonPrimitive()) {
         return jsonElement.getAsString();
      } else {
         return jsonElement.isJsonObject() && jsonElement.getAsJsonObject().has("path") ? jsonElement.getAsJsonObject().get("path").getAsString() : null;
      }
   }

   private static String getArrayTexturePath(Map<String, JsonElement> materialToId, Map<String, String> paths, Map<String, String> nameToPath, String arrayName, int variantId) {
      JsonElement jsonElement = (JsonElement)materialToId.get(arrayName);
      if (jsonElement != null) {
         return resolveVariant(jsonElement, variantId);
      } else {
         String directPath = (String)paths.get(arrayName);
         if (directPath != null) {
            return directPath;
         } else {
            int index = arrayName.indexOf(95);
            if (index > 0 && arrayName.indexOf(95, index + 1) < 0) {
               String reversedName = arrayName.substring(index + 1) + "_" + arrayName.substring(0, index);
               JsonElement reversedElement = (JsonElement)materialToId.get(reversedName);
               if (reversedElement != null) {
                  return resolveVariant(reversedElement, variantId);
               }

               String reversedPath = (String)paths.get(reversedName);
               if (reversedPath != null) {
                  return reversedPath;
               }
            }

            String blockName = (String)nameToPath.get(arrayName);
            JsonElement blockElement = blockName == null ? null : (JsonElement)materialToId.get(blockName);
            return blockElement == null ? null : resolveVariant(blockElement, variantId);
         }
      }
   }

   private static String resolveVariant(JsonElement jsonElement, int variantIndex) {
      if (!jsonElement.isJsonArray()) {
         return getTexturePath(jsonElement);
      } else {
         JsonArray jsonArray = jsonElement.getAsJsonArray();
         if (jsonArray.size() == 0) {
            return null;
         } else {
            int size = Math.min(Math.max(variantIndex, 0), jsonArray.size() - 1);
            return getTexturePath(jsonArray.get(size));
         }
      }
   }

   private static JsonElement loadItemStatesFromGeyser() {
      try {
         File file = new File(GeyserApi.api().getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
         ZipFile zipFile = new ZipFile(file);

         Object result;
         geyserArchive: {
            JsonElement jsonElement;
            try {
               ZipEntry zipEntry = null;
               int[] itemIds = null;
               Enumeration enumeration = zipFile.entries();

               while (enumeration.hasMoreElements()) {
                  ZipEntry candidateEntry = (ZipEntry)enumeration.nextElement();
                  String name = candidateEntry.getName();
                  if (name.startsWith("bedrock/runtime_item_states.") && name.endsWith(".json")) {
                     int[] candidateVersion = normalize(parseVersion(name.substring("bedrock/runtime_item_states.".length(), name.length() - ".json".length())));
                     if (candidateVersion != null && (itemIds == null || compareVersion(candidateVersion, itemIds) > 0)) {
                        zipEntry = candidateEntry;
                        itemIds = candidateVersion;
                     }
                  }
               }

               if (zipEntry == null) {
                  result = null;
                  break geyserArchive;
               }

               BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(zipFile.getInputStream(zipEntry), StandardCharsets.UTF_8));

               try {
                  SendMessage.infoMessage("Reading bedrock item ids from the installed Geyser instance (" + zipEntry.getName() + ")");
                  jsonElement = new JsonParser().parse(bufferedReader);
               } catch (Throwable exception) {
                  try {
                     bufferedReader.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }

                  throw exception;
               }

               bufferedReader.close();
            } catch (Throwable exception) {
               try {
                  zipFile.close();
               } catch (Throwable closeException) {
                  exception.addSuppressed(closeException);
               }

               throw exception;
            }

            zipFile.close();
            return jsonElement;
         }

         zipFile.close();
         return (JsonElement)result;
      } catch (Throwable exception) {
         SendMessage.warnMessage("Could not read item ids from the local Geyser instance (" + exception.getMessage() + "), falling back to a downloaded copy");
         return null;
      }
   }

   private static String fetchLatestPaletteVersion() throws IOException {
      String latestVersion = null;
      int[] bestVersion = null;

      for (JsonElement jsonElement : new JsonParser()
         .parse(download("https://api.github.com/repos/GeyserMC/Geyser/contents/core/src/main/resources/bedrock?ref=master"))
         .getAsJsonArray()) {
         String asString = jsonElement.getAsJsonObject().get("name").getAsString();
         if (asString.startsWith("runtime_item_states.") && asString.endsWith(".json")) {
            String itemId = asString.substring("runtime_item_states.".length(), asString.length() - ".json".length());
            int[] candidateVersion = normalize(parseVersion(itemId));
            if (candidateVersion != null && (bestVersion == null || compareVersion(candidateVersion, bestVersion) > 0)) {
               latestVersion = itemId;
               bestVersion = candidateVersion;
            }
         }
      }

      return latestVersion;
   }

   private static JsonElement downloadItemStates(String itemId) throws IOException {
      return loadJson(
         cacheDir,
         "runtime_item_states." + itemId + ".json",
         "https://raw.githubusercontent.com/GeyserMC/Geyser/master/core/src/main/resources/bedrock/runtime_item_states.%version%.json"
            .replace("%version%", itemId),
         cacheExpiryHours,
         forceUpdate
      );
   }

   private static int[] parseVersion(String versionString) {
      String[] parts = versionString.split("[._]");
      int[] versionParts = new int[parts.length];

      for (int index = 0; index < parts.length; index++) {
         try {
            versionParts[index] = Integer.parseInt(parts[index]);
         } catch (NumberFormatException exception) {
            return null;
         }
      }

      return versionParts;
   }

   private static int[] normalize(int[] versionParts) {
      return versionParts != null && versionParts.length > 1 && versionParts[0] == 1 ? Arrays.copyOfRange(versionParts, 1, versionParts.length) : versionParts;
   }

   private static int compareVersion(int[] versionA, int[] versionB) {
      for (int index = 0; index < Math.max(versionA.length, versionB.length); index++) {
         int comparison = Integer.compare(index < versionA.length ? versionA[index] : 0, index < versionB.length ? versionB[index] : 0);
         if (comparison != 0) {
            return comparison;
         }
      }

      return 0;
   }

   private static JsonElement loadJson(File file, String cacheFileName, String downloadUrl, long cacheExpiryHours, boolean forceUpdate) throws IOException {
      File cacheFile = new File(file, cacheFileName);
      if (!forceUpdate && cacheExpiryHours >= 0L && cacheFile.isFile() && System.currentTimeMillis() - cacheFile.lastModified() < TimeUnit.HOURS.toMillis(cacheExpiryHours)) {
         try {
            BufferedReader bufferedReader = Files.newBufferedReader(cacheFile.toPath(), StandardCharsets.UTF_8);

            JsonElement jsonElement;
            try {
               jsonElement = new JsonParser().parse(bufferedReader);
            } catch (Throwable exception) {
               if (bufferedReader != null) {
                  try {
                     bufferedReader.close();
                  } catch (Throwable closeException) {
                     exception.addSuppressed(closeException);
                  }
               }

               throw exception;
            }

            if (bufferedReader != null) {
               bufferedReader.close();
            }

            return jsonElement;
         } catch (Exception exception) {
            SendMessage.warnMessage("Failed to read cached '" + cacheFileName + "' (" + exception.getMessage() + "), retrying...");
         }
      }

      String downloadedContent = download(downloadUrl);
      JsonElement jsonElement = new JsonParser().parse(downloadedContent);
      if (cacheExpiryHours >= 0L) {
         try {
            if (file.isDirectory() || file.mkdirs()) {
               Files.write(cacheFile.toPath(), downloadedContent.getBytes(StandardCharsets.UTF_8));
            }
         } catch (IOException exception) {
            SendMessage.warnMessage("Failed to cache '" + cacheFileName + "' (" + exception.getMessage() + ")");
         }
      }

      return jsonElement;
   }

   private static String download(String downloadUrl) throws MalformedURLException, IOException {
      HttpURLConnection httpURLConnection = (HttpURLConnection)new URL(downloadUrl).openConnection();
      httpURLConnection.setConnectTimeout(10000);
      httpURLConnection.setReadTimeout(15000);
      httpURLConnection.setRequestProperty("User-Agent", "OnyxShop");
      int responseCode = httpURLConnection.getResponseCode();
      if (responseCode != 200) {
         throw new IOException("HTTP " + responseCode + " from " + downloadUrl + ", make sure the server has a valid ethernet connection");
      } else {
         BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(httpURLConnection.getInputStream(), StandardCharsets.UTF_8));

         String responseBody;
         try {
            StringBuilder builder = new StringBuilder();
            char[] character = new char[8192];

            int charsRead;
            while ((charsRead = bufferedReader.read(character)) != -1) {
               builder.append(character, 0, charsRead);
            }

            responseBody = builder.toString();
         } catch (Throwable exception) {
            try {
               bufferedReader.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         bufferedReader.close();
         return responseBody;
      }
   }

   private static String getValue(String identifier) {
      int index = identifier.indexOf(58);
      return (index >= 0 ? identifier.substring(index + 1) : identifier).toLowerCase(Locale.ROOT);
   }

   public static String getIcon(ItemStack itemStack, Player player) {
      boolean data = plugin.versionHandler.hasData(itemStack, NBTMaps.ENCHANTMENTS.getTag());
      if (itemStack.getType() == Material.PLAYER_HEAD
         || plugin.versionHandler.hasData(itemStack, NBTMaps.CUSTOM_MODEL_DATA.getTag())
         || ServerInfo.supportsComponents() && plugin.versionHandler.hasData(itemStack, NBTMaps.ITEM_MODEL.getTag())) {
         String icon = GeyserCustomIcons.getIcon(itemStack, itemStack.getType().getKey().toString(), player, data);
         return icon == null ? getIcon(itemStack, data) : icon;
      } else {
         return getIcon(itemStack, data);
      }
   }

   public static String getTexturePath(ItemStack itemStack) {
      return ITEM_TEXTURE_PATHS.get(XMaterial.matchXMaterial(itemStack));
   }

   private static String getIcon(ItemStack itemStack, boolean useBlockStateId) {
      Integer itemId = ITEM_IDS.get(XMaterial.matchXMaterial(itemStack));
      return itemId == null ? null : String.valueOf(useBlockStateId ? itemId + 32768 : itemId);
   }
}
