package com.onyxshop.util;

import com.google.common.collect.LinkedHashMultimap;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.SocketException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.Lang;
import com.onyxshop.files.SkullCache;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.util.exceptions.ItemLoadException;
import net.minecraft.world.item.component.ResolvableProfile;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

/**
 * Reads and writes player-head textures. Texture data is fetched from the Mojang
 * session API, cached in {@link SkullCache}, and applied through NMS reflection so
 * the same code works across the supported server versions and mappings.
 *
 * <p>The reflection handles are resolved once in the static initializer and only
 * read afterwards. Network fetches dispatched through the async overload go through the plugin
 * scheduler and do not block the calling thread; the synchronous path ({@code async == false})
 * fetches on the caller and therefore must not be used from the server thread. The public
 * {@code setSkullTexture} methods update the item later, possibly on a different tick.</p>
 */
public class SkullUtil {
   private static final String VALUE_PROPERTY = "{\"textures\":{\"SKIN\":";
   private static OnyxShop plugin;
   private static SkullCache SKULL_CACHE;
   private static Field VALUE;
   private static Field MODERN_PROFILE = null;
   private static Method PROFILE_SETTER = null;
   private static Field PROFILE;
   private static Field VAL;
   private static Field SIG;
   private static Field propertyMap;
   private static Method createResolved;
   private static boolean rateLimit = false;
   private static final Function<GameProfile, PropertyMap> propertiesMethod = getPropertiesMethod();
   private static final Function<GameProfile, String> nameMethod = getNameMethod();
   private static Class<?> profileClass;

   public static PropertyMap getProperties(GameProfile gameProfile) {
      return propertiesMethod.apply(gameProfile);
   }

   public static String getName(GameProfile gameProfile) {
      return nameMethod.apply(gameProfile);
   }

   public SkullUtil(OnyxShop plugin) {
      SKULL_CACHE = new SkullCache(plugin);
      SkullUtil.plugin = plugin;
   }

   public void saveCache() {
      SKULL_CACHE.write();
   }

   public static ItemStack getHDBHead(String itemId) throws ItemLoadException {
      if (plugin.getItemManager().getHdbHook() == null) {
         throw new ItemLoadException(Lang.CANNOT_CREATE_ITEM_FROM_PLUGIN.get());
      } else {
         return plugin.getItemManager().getHdbHook().getItem(itemId);
      }
   }

   private static String getPost(String urlString) throws IOException {
      URL url = new URL(urlString);
      BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(url.openStream()));
      StringBuilder builder = new StringBuilder();

      for (String line : bufferedReader.lines().collect(Collectors.toList())) {
         builder.append(line);
      }

      bufferedReader.close();
      return builder.toString().replaceAll(" ", "");
   }

   private static void cache(Consumer<String> textureCallback, ItemStack itemStack, String itemId) {
      if (!itemId.equals("CS-CoreLib")) {
         try {
            String profileJson = getPost("https://api.minecraftservices.com/minecraft/profile/lookup/name/" + itemId);
            String profileId = (String)((JSONObject)new JSONParser().parse(profileJson)).get("id");
            String sessionJson = getPost("https://sessionserver.mojang.com/session/minecraft/profile/" + profileId + "?unsigned=false");
            JSONObject jsonObject = (JSONObject)((JSONArray)((JSONObject)new JSONParser().parse(sessionJson)).get("properties")).get(0);
            textureCallback.accept(getTextureURL(JsonUtil.getString(jsonObject, "value")));
         } catch (FileNotFoundException exception) {
            textureCallback.accept(" ");
         } catch (SocketException exception) {
            SendMessage.logDebugMessage(
               "Socket exception occurred while trying to retrieve skull texture for player '" + itemId + "', trying again in 5 seconds..."
            );
            plugin.runTaskLaterAsync(() -> cache(textureCallback, itemStack, itemId), 100L);
         } catch (UnknownHostException exception) {
         } catch (IOException exception) {
            if (exception.getMessage().contains("429")) {
               if (!rateLimit) {
                  SendMessage.logDebugMessage(
                     "Mojang started to rate limit our connections while trying to retrieve a skull texture, trying again in 60 seconds..."
                  );
                  rateLimit = true;
               }

               plugin.runTaskLaterAsync(() -> {
                  cache(textureCallback, itemStack, itemId);
                  rateLimit = false;
               }, 1200L);
            } else {
               SendMessage.warnMessage("Failed to retrieve skull texture for player '" + itemId + "'");
               exception.printStackTrace();
            }
         } catch (Exception exception) {
            SendMessage.warnMessage("Failed to retrieve skull texture for player '" + itemId + "'");
            exception.printStackTrace();
         }
      }
   }

   public static String getPlayerSkullTexture(Object profileObject) {
      try {
         String decodedTextures = new String(Base64.getDecoder().decode((String)VALUE.get(profileObject)));
         JsonObject jsonObject = ((JsonObject)new Gson().fromJson(decodedTextures, JsonObject.class)).get("textures").getAsJsonObject();
         jsonObject.get("SKIN").getAsJsonObject().remove("metadata");
         return Base64.getEncoder().encodeToString(("{\"textures\":" + jsonObject + "}").getBytes());
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to get skull texture from item");
         exception.printStackTrace();
         return null;
      }
   }

   private static String getSkullProfile(SkullMeta skullMeta) {
      try {
         return getName(getProfile(skullMeta));
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to get skull texture from item");
         exception.printStackTrace();
         return null;
      }
   }

   public static String getSkullTexture(SkullMeta skullMeta) {
      try {
         return getSkullTexture(getProfile(skullMeta));
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to get skull texture from item");
         exception.printStackTrace();
         return null;
      }
   }

   private static GameProfile getProfile(SkullMeta skullMeta) throws IllegalAccessException {
      Object profileHolder = PROFILE.get(skullMeta);
      return (GameProfile)(profileClass == GameProfile.class ? profileHolder : MODERN_PROFILE.get(profileHolder));
   }

   private static String getSkullTexture(GameProfile gameProfile) {
      if (gameProfile != null && !getProperties(gameProfile).get("textures").isEmpty()) {
         for (Property property : getProperties(gameProfile).get("textures")) {
            String texture = getValue(property);
            if (!texture.isEmpty()) {
               return texture;
            }
         }
      }

      return null;
   }

   public static String getTextureURL(String base64Texture) {
      String decodedJson = new String(Base64.getDecoder().decode(base64Texture));

      try {
         JSONObject jsonObject = (JSONObject)new JSONParser().parse(decodedJson);
         String skinUrl = ((JSONObject)jsonObject.get("textures")).get("SKIN").toString().replace("\\", "").replace("https://", "http://");
         return encodeTexture(skinUrl);
      } catch (ParseException exception) {
         return "";
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to get skull texture from item: " + decodedJson);
         exception.printStackTrace();
         return null;
      }
   }

   private static String encodeTexture(String textureJson) {
      return Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":" + textureJson + "}}").getBytes());
   }

   public static boolean hasSkullOwner(SkullMeta skullMeta) {
      try {
         GameProfile gameProfile = getProfile(skullMeta);
         if (gameProfile != null && !getProperties(gameProfile).get("textures").isEmpty()) {
            for (Property property : getProperties(gameProfile).get("textures")) {
               String signature = getSignature(property);
               if (signature != null && !signature.isEmpty()) {
                  return true;
               }
            }
         }
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to get skull owner from item " + skullMeta.toString());
         exception.printStackTrace();
      }

      return false;
   }

   public static boolean isSimilarSkull(ItemStack first, ItemStack second) {
      return getSkullTexture((SkullMeta)first.getItemMeta()).equals(getSkullTexture((SkullMeta)second.getItemMeta()));
   }

   public static boolean isSimilarTexture(GameProfile first, GameProfile second) {
      try {
         return getSkullTexture(first).equals(getSkullTexture(second));
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to match skull texture from item");
         exception.printStackTrace();
         return false;
      }
   }

   public static void setSkullTextureFromHash(SkullMeta skullMeta, String textureHash) {
      GameProfile gameProfile = createNewProfile(UUID.nameUUIDFromBytes(textureHash.getBytes(StandardCharsets.UTF_8)), skullMeta.hasOwner() ? getSkullProfile(skullMeta) : "");
      getProperties(gameProfile).put("textures", new Property("textures", textureHash));
      applySkullProfile(gameProfile, skullMeta);
   }

   /**
    * Applies the cached texture for {@code itemId}, fetching it when absent.
    *
    * @param async when true the Mojang lookup is dispatched asynchronously; the
    *     item may be updated on a later tick
    */
   public static void setSkullTexture(ItemStack itemStack, SkullMeta skullMeta, String itemId, boolean async) {
      String cachedTexture = SKULL_CACHE.getSkull(itemId);
      if (cachedTexture == null) {
         Consumer<String> textureCallback = texture -> {
            SKULL_CACHE.cacheSkull(itemId, texture);
            plugin.runTaskLater(() -> {
               SkullMeta appliedMeta = (SkullMeta)itemStack.getItemMeta();
               setSkullTexture(appliedMeta, itemId, texture);
               itemStack.setItemMeta(appliedMeta);
            }, 1L);
         };
         if (async) {
            plugin.runTaskLaterAsync(() -> cache(textureCallback, itemStack, itemId), 1L);
         } else {
            cache(textureCallback, itemStack, itemId);
         }
      } else if (skullMeta == null) {
         SkullMeta appliedMeta = (SkullMeta)itemStack.getItemMeta();
         setSkullTexture(appliedMeta, itemId, cachedTexture);
         itemStack.setItemMeta(appliedMeta);
      } else {
         setSkullTexture(skullMeta, itemId, cachedTexture);
      }
   }

   /**
    * Resolves the texture (using {@code texture} when provided, otherwise the
    * cache) and hands the resulting profile to {@code profileCallback}.
    */
   public static void setSkullTexture(Consumer<Object> profileCallback, ItemStack itemStack, SkullMeta skullMeta, String itemId, String texture) {
      String resolvedTexture = texture == null ? SKULL_CACHE.getSkull(itemId) : texture;
      if (resolvedTexture == null) {
         plugin.runTaskLaterAsync(() -> cache(fetchedTexture -> {
            SKULL_CACHE.cacheSkull(itemId, fetchedTexture);
            plugin.runTask(() -> {
               try {
                  profileCallback.accept(getProfile(itemId, fetchedTexture));
               } catch (Exception exception) {
                  SendMessage.warnMessage("Failed to retrieve skull texture for player '" + itemId + "'");
                  exception.printStackTrace();
               }
            });
         }, itemStack, itemId), 1L);
      } else if (skullMeta == null) {
         SkullMeta appliedMeta = (SkullMeta)itemStack.getItemMeta();
         setSkullTexture(appliedMeta, itemId, resolvedTexture);
         itemStack.setItemMeta(appliedMeta);
      } else {
         setSkullTexture(skullMeta, itemId, resolvedTexture);
      }
   }

   private static void setSkullTexture(SkullMeta skullMeta, String itemId, String texture) {
      applySkullProfile(getProfile(itemId, texture), skullMeta);
   }

   private static Object getProfile(String itemId, String texture) {
      GameProfile gameProfile = createNewProfile(UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8)), itemId);
      getProperties(gameProfile).put("textures", new Property("textures", texture));
      return gameProfile;
   }

   /**
    * Installs a {@link GameProfile} (or its modern resolved form) onto a skull
    * meta through the cached reflection handles. Failures are logged and leave
    * the meta untouched.
    */
   public static void applySkullProfile(Object profileObject, SkullMeta skullMeta) {
      try {
         if (PROFILE_SETTER != null) {
            PROFILE_SETTER.invoke(skullMeta, profileClass == GameProfile.class ? profileObject : getModernProfile((GameProfile)profileObject));
         } else {
            PROFILE.set(skullMeta, profileObject);
         }
      } catch (IllegalAccessException | IllegalArgumentException | ExceptionInInitializerError | InvocationTargetException exception) {
         SendMessage.logDebugMessage("Failed to create skull texture");
         exception.printStackTrace();
      }
   }

   /**
    * Reads the player's current skin and refreshes the cache entry when it
    * changed. Failures are swallowed because skins are cosmetic.
    */
   public static void updateTexture(Player player) {
      String texture = null;

      try {
         Method method = player.getClass().getDeclaredMethod(plugin.version > 117 ? "getPlayerProfile" : "getProfile");
         method.setAccessible(true);
         if (plugin.version > 117) {
            String skinUrl = ((PlayerProfile)method.invoke(player)).getTextures().getSkin().toString();
            if (skinUrl == null) {
               return;
            }

            texture = encodeTexture("{\"url\":\"" + skinUrl + "\"}");
         } else {
            texture = getSkullTexture((GameProfile)method.invoke(player));
            if (texture == null) {
               return;
            }

            texture = getTextureURL(texture);
         }
      } catch (Exception exception) {
      }

      if (texture != null) {
         SkullCache.PlayerTexture playerTexture = SKULL_CACHE.getTexture(player.getName());
         if (playerTexture == null) {
            SKULL_CACHE.cacheSkull(player.getName(), texture);
         } else {
            try {
               if (!texture.equalsIgnoreCase(playerTexture.getTexture())) {
                  SendMessage.logDebugMessage("Detected skin change of " + player.getName() + ", updating cached skin...");
                  SKULL_CACHE.cacheSkull(player.getName(), texture);
               }
            } catch (ArrayIndexOutOfBoundsException exception) {
            }
         }
      }
   }

   private static String getValue(Property property) {
      try {
         return (String)VAL.get(property);
      } catch (IllegalAccessException exception) {
         SendMessage.warnMessage("A error occurred while reading skull");
         exception.printStackTrace();
         return "";
      }
   }

   private static String getSignature(Property property) {
      try {
         return (String)SIG.get(property);
      } catch (IllegalAccessException exception) {
         SendMessage.warnMessage("A error occurred while reading skull");
         exception.printStackTrace();
         return null;
      }
   }

   private static GameProfile createNewProfile(UUID uniqueId, String playerName) {
      if (ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_21_R6)) {
         try {
            PropertyMap newProperties = new PropertyMap(LinkedHashMultimap.create());
            propertyMap.set(newProperties, LinkedHashMultimap.create());
            return new GameProfile(uniqueId, playerName, newProperties);
         } catch (IllegalAccessException exception) {
            SendMessage.errorMessage("Failed to create modern player profile properties map");
            throw new RuntimeException(exception);
         }
      } else {
         return new GameProfile(uniqueId, playerName);
      }
   }

   private static ResolvableProfile getModernProfile(GameProfile gameProfile) {
      try {
         return ServerInfo.getVersion().newerOrEqualAs(ServerInfo.Version.v1_21_R6)
            ? (ResolvableProfile)createResolved.invoke(null, gameProfile)
            : ResolvableProfile.class.getDeclaredConstructor(GameProfile.class).newInstance(gameProfile);
      } catch (Exception exception) {
         SendMessage.errorMessage("Failed to create modern player profile instance");
         throw new RuntimeException(exception);
      }
   }

   private static Function<GameProfile, PropertyMap> getPropertiesMethod() {
      try {
         Method method = GameProfile.class.getMethod("getProperties");
         return profile -> {
            try {
               return (PropertyMap)method.invoke(profile);
            } catch (Exception exception) {
               throw new RuntimeException(exception);
            }
         };
      } catch (NoSuchMethodException exception) {
         return GameProfile::properties;
      }
   }

   private static Function<GameProfile, String> getNameMethod() {
      try {
         Method method = GameProfile.class.getMethod("getName");
         return profile -> {
            try {
               return (String)method.invoke(profile);
            } catch (Exception exception) {
               throw new RuntimeException(exception);
            }
         };
      } catch (NoSuchMethodException exception) {
         return GameProfile::name;
      }
   }

   static {
      SkullMeta skullMeta = (SkullMeta)new ItemStack(XMaterial.PLAYER_HEAD.parseMaterial()).getItemMeta();

      try {
         if (skullMeta.getClass().getDeclaredField("profile").getType() == GameProfile.class) {
            throw new NoSuchFieldException();
         }

         profileClass = Class.forName("net.minecraft.world.item.component.ResolvableProfile");

         for (Field field : profileClass.getDeclaredFields()) {
            if (field.getType().equals(GameProfile.class)) {
               MODERN_PROFILE = field;
               field.setAccessible(true);
               break;
            }
         }
      } catch (SecurityException | ClassNotFoundException | LinkageError | NoSuchFieldException exception) {
         profileClass = GameProfile.class;
      }

      try {
         PROFILE_SETTER = skullMeta.getClass().getDeclaredMethod("setProfile", profileClass);
         PROFILE_SETTER.setAccessible(true);
      } catch (SecurityException | NoSuchMethodException exception) {
      }

      try {
         createResolved = Class.forName("net.minecraft.world.item.component.ResolvableProfile")
            .getDeclaredMethod(ServerInfo.usesMojangMappings() ? "createResolved" : "a", GameProfile.class);
         createResolved.setAccessible(true);
      } catch (NoSuchMethodException exception) {
      } catch (ClassNotFoundException exception) {
      }

      try {
         PROFILE = skullMeta.getClass().getDeclaredField("profile");
         PROFILE.setAccessible(true);
      } catch (SecurityException | NoSuchFieldException exception) {
         exception.printStackTrace();
      }

      Property property = new Property("", "");

      try {
         VAL = property.getClass().getDeclaredField("value");
         VAL.setAccessible(true);
         SIG = property.getClass().getDeclaredField("signature");
         SIG.setAccessible(true);
      } catch (SecurityException | NoSuchFieldException exception) {
         exception.printStackTrace();
      }

      try {
         Class propertyMapClass = Class.forName("com.mojang.authlib.properties.PropertyMap");
         propertyMap = propertyMapClass.getDeclaredField("properties");
         propertyMap.setAccessible(true);
         Class skinDataClass = Class.forName("org.geysermc.floodgate.skin.SkinDataImpl");
         VALUE = skinDataClass.getDeclaredField("value");
         VALUE.setAccessible(true);
      } catch (SecurityException | NoSuchFieldException exception) {
         exception.printStackTrace();
      } catch (ClassNotFoundException exception) {
      }
   }
}
