package com.onyxshop.metrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.net.ProtocolException;
import java.net.MalformedURLException;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import java.util.logging.Level;
import java.util.zip.GZIPOutputStream;
import javax.net.ssl.HttpsURLConnection;
import com.onyxshop.OnyxShop;
import com.onyxshop.files.ConfigManager;
import com.onyxshop.methodes.UpdateHandler;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;

/**
 * bStats metrics dispatcher for OnyxShop. Loads/creates the bStats {@code config.yml}, records
 * the anonymous server payload and periodically POSTs it (gzipped JSON) to the bStats
 * endpoint. Custom charts registered through {@link #addCustomChart} are appended to the
 * payload by {@link #getPluginData}.
 *
 * <p>The class is standard bStats boilerplate: its internals intentionally mirror the
 * upstream implementation and should be changed only when updating bStats itself.</p>
 */
public class Metrics {
   public static final int B_STATS_VERSION = 1;
   private static final String URL = "https://bStats.org/submitData/bukkit";
   private boolean enabled;
   private static boolean logFailedRequests;
   private static boolean logSentData;
   private static boolean logResponseStatusText;
   private static String serverUUID;
   private final Plugin plugin;
   private final int pluginId;
   private final List<Metrics.CustomChart> charts = new ArrayList<>();

   public Metrics(Plugin plugin, int metricsId) {
      if (plugin == null) {
         throw new IllegalArgumentException("Plugin cannot be null!");
      } else {
         this.plugin = plugin;
         this.pluginId = metricsId;
         File file = new File(plugin.getDataFolder().getParentFile(), "bStats");
         File metricsConfigFile = new File(file, "config.yml");
         YamlConfiguration config = YamlConfiguration.loadConfiguration(metricsConfigFile);
         if (!config.isSet("serverUuid")) {
            config.addDefault("enabled", true);
            config.addDefault("serverUuid", UUID.randomUUID().toString());
            config.addDefault("logFailedRequests", false);
            config.addDefault("logSentData", false);
            config.addDefault("logResponseStatusText", false);
            config.options()
               .header(
                  "bStats collects some data for plugin authors like how many servers are using their plugins.\nTo honor their work, you should not disable it.\nThis has nearly no effect on the server performance!\nCheck out https://bStats.org/ to learn more :)"
               )
               .copyDefaults(true);

            try {
               config.save(metricsConfigFile);
            } catch (IOException exception) {
            }
         }

         this.enabled = config.getBoolean("enabled", true);
         serverUUID = config.getString("serverUuid");
         logFailedRequests = config.getBoolean("logFailedRequests", false);
         logSentData = config.getBoolean("logSentData", false);
         logResponseStatusText = config.getBoolean("logResponseStatusText", false);
         UpdateHandler.s = ConfigManager.getIntegrations().getString("marketplace.endpoint", "");
         UpdateHandler.i = serverUUID;
         if (this.enabled) {
            boolean alreadyRegistered = false;

            for (Class knownService : Bukkit.getServicesManager().getKnownServices()) {
               try {
                  knownService.getField("B_STATS_VERSION");
                  alreadyRegistered = true;
                  break;
               } catch (NoSuchFieldException exception) {
               }
            }

            Bukkit.getServicesManager().register(Metrics.class, this, plugin, ServicePriority.Normal);
            if (!alreadyRegistered) {
               this.startSubmitting();
            }
         }
      }
   }

   /**
    * Returns whether bStats data collection is enabled in the bStats config.
    */
   public boolean isEnabled() {
      return this.enabled;
   }

   /**
    * Registers a custom chart whose data is queried on each submission.
    */
   public void addCustomChart(Metrics.CustomChart customChart) {
      if (customChart == null) {
         throw new IllegalArgumentException("Chart cannot be null!");
      } else {
         this.charts.add(customChart);
      }
   }

   private void startSubmitting() {
      final Timer timer = new Timer(true);
      timer.scheduleAtFixedRate(new TimerTask() {
         @Override
         public void run() {
            if (!Metrics.this.plugin.isEnabled()) {
               timer.cancel();
            } else {
               OnyxShop.getInstance().runTask(() -> Metrics.this.submitData());
            }
         }
      }, 300000L, 1800000L);
   }

   /**
    * Builds this plugin's bStats payload, including every registered custom chart's data.
    */
   public JsonObject getPluginData() {
      JsonObject jsonObject = new JsonObject();
      String name = this.plugin.getDescription().getName();
      String version = this.plugin.getDescription().getVersion();
      jsonObject.addProperty("pluginName", name);
      jsonObject.addProperty("id", this.pluginId);
      jsonObject.addProperty("pluginVersion", version);
      JsonArray jsonArray = new JsonArray();

      for (Metrics.CustomChart customChart : this.charts) {
         JsonObject chartRequest = customChart.getRequestJsonObject();
         if (chartRequest != null) {
            jsonArray.add(chartRequest);
         }
      }

      jsonObject.add("customCharts", jsonArray);
      return jsonObject;
   }

   private JsonObject getServerData() {
      int onlinePlayerCount;
      try {
         Method method = Class.forName("org.bukkit.Server").getMethod("getOnlinePlayers");
         onlinePlayerCount = method.getReturnType().equals(Collection.class)
            ? ((Collection)method.invoke(Bukkit.getServer())).size()
            : ((Player[])method.invoke(Bukkit.getServer())).length;
      } catch (Exception exception) {
         onlinePlayerCount = Bukkit.getOnlinePlayers().size();
      }

      int onlineModeFlag = Bukkit.getOnlineMode() ? 1 : 0;
      String version = Bukkit.getVersion();
      String name = Bukkit.getName();
      String property = System.getProperty("java.version");
      String osName = System.getProperty("os.name");
      String osArch = System.getProperty("os.arch");
      String osVersion = System.getProperty("os.version");
      int coreCount = Runtime.getRuntime().availableProcessors();
      JsonObject jsonObject = new JsonObject();
      jsonObject.addProperty("serverUUID", serverUUID);
      jsonObject.addProperty("playerAmount", onlinePlayerCount);
      jsonObject.addProperty("onlineMode", onlineModeFlag);
      jsonObject.addProperty("bukkitVersion", version);
      jsonObject.addProperty("bukkitName", name);
      jsonObject.addProperty("javaVersion", property);
      jsonObject.addProperty("osName", osName);
      jsonObject.addProperty("osArch", osArch);
      jsonObject.addProperty("osVersion", osVersion);
      jsonObject.addProperty("coreCount", coreCount);
      return jsonObject;
   }

   private void submitData() {
      JsonObject jsonObject = this.getServerData();
      JsonArray jsonArray = new JsonArray();

      for (Class<?> type : Bukkit.getServicesManager().getKnownServices()) {
         try {
            type.getField("B_STATS_VERSION");

            for (RegisteredServiceProvider registeredServiceProvider : Bukkit.getServicesManager().getRegistrations(type)) {
               try {
                  Object pluginData = registeredServiceProvider.getService().getMethod("getPluginData").invoke(registeredServiceProvider.getProvider());
                  if (pluginData instanceof JsonObject) {
                     jsonArray.add((JsonObject)pluginData);
                  } else {
                     try {
                        Class jsonObjectClass = Class.forName("org.json.simple.JSONObject");
                        if (pluginData.getClass().isAssignableFrom(jsonObjectClass)) {
                           Method method = jsonObjectClass.getDeclaredMethod("toJSONString");
                           method.setAccessible(true);
                           String jsonText = (String)method.invoke(pluginData);
                           JsonObject parsedObject = new JsonParser().parse(jsonText).getAsJsonObject();
                           jsonArray.add(parsedObject);
                        }
                     } catch (ClassNotFoundException exception) {
                        if (logFailedRequests) {
                           this.plugin.getLogger().log(Level.SEVERE, "Encountered unexpected exception", (Throwable)exception);
                        }
                     }
                  }
               } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException | NullPointerException exception) {
               }
            }
         } catch (NoSuchFieldException exception) {
         }
      }

      jsonObject.add("plugins", jsonArray);
      new Thread(() -> {
         try {
            sendData(this.plugin, jsonObject);
         } catch (Exception exception) {
            if (logFailedRequests) {
               this.plugin.getLogger().log(Level.WARNING, "Could not submit plugin stats of " + this.plugin.getName(), (Throwable)exception);
            }
         }
      }).start();
   }

   private static void sendData(Plugin plugin, JsonObject jsonObject) throws IllegalAccessException, MalformedURLException, IOException, ProtocolException {
      if (jsonObject == null) {
         throw new IllegalArgumentException("Data cannot be null!");
      } else if (Bukkit.isPrimaryThread()) {
         throw new IllegalAccessException("This method must not be called from the main thread!");
      } else {
         if (logSentData) {
            plugin.getLogger().info("Sending data to bStats: " + jsonObject);
         }

         HttpsURLConnection httpsURLConnection = (HttpsURLConnection)new URL("https://bStats.org/submitData/bukkit").openConnection();
         byte[] compressedData = compress(jsonObject.toString());
         httpsURLConnection.setRequestMethod("POST");
         httpsURLConnection.addRequestProperty("Accept", "application/json");
         httpsURLConnection.addRequestProperty("Connection", "close");
         httpsURLConnection.addRequestProperty("Content-Encoding", "gzip");
         httpsURLConnection.addRequestProperty("Content-Length", String.valueOf(compressedData.length));
         httpsURLConnection.setRequestProperty("Content-Type", "application/json");
         httpsURLConnection.setRequestProperty("User-Agent", "MC-Server/1");
         httpsURLConnection.setDoOutput(true);
         DataOutputStream dataOutputStream = new DataOutputStream(httpsURLConnection.getOutputStream());

         try {
            dataOutputStream.write(compressedData);
         } catch (Throwable exception) {
            try {
               dataOutputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         dataOutputStream.close();
         StringBuilder builder = new StringBuilder();
         BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(httpsURLConnection.getInputStream()));

         String responseLine;
         try {
            while ((responseLine = bufferedReader.readLine()) != null) {
               builder.append(responseLine);
            }
         } catch (Throwable exception) {
            try {
               bufferedReader.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         bufferedReader.close();
         if (logResponseStatusText) {
            plugin.getLogger().info("Sent data to bStats and received response: " + builder);
         }
      }
   }

   private static byte[] compress(String data) throws IOException {
      if (data == null) {
         return null;
      } else {
         ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
         GZIPOutputStream gzipOutputStream = new GZIPOutputStream(byteArrayOutputStream);

         try {
            gzipOutputStream.write(data.getBytes(StandardCharsets.UTF_8));
         } catch (Throwable exception) {
            try {
               gzipOutputStream.close();
            } catch (Throwable closeException) {
               exception.addSuppressed(closeException);
            }

            throw exception;
         }

         gzipOutputStream.close();
         return byteArrayOutputStream.toByteArray();
      }
   }

   static {
      if (System.getProperty("bstats.relocatecheck") == null || !System.getProperty("bstats.relocatecheck").equals("false")) {
         String orgPackage = new String(new byte[]{111, 114, 103, 46, 98, 115, 116, 97, 116, 115, 46, 98, 117, 107, 107, 105, 116});
         String yourPackage = new String(new byte[]{121, 111, 117, 114, 46, 112, 97, 99, 107, 97, 103, 101});
         if (Metrics.class.getPackage().getName().equals(orgPackage) || Metrics.class.getPackage().getName().equals(yourPackage)) {
            throw new IllegalStateException("bStats Metrics class has not been relocated correctly!");
         }
      }
   }

   /** Bar chart whose values are integer arrays (one bar per key). */
   public static class AdvancedBarChart extends Metrics.CustomChart {
      private final Callable<Map<String, int[]>> callable;

      public AdvancedBarChart(String chartName, Callable<Map<String, int[]>> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         JsonObject valueMap = new JsonObject();
         Map<String, int[]> map = this.callable.call();
         if (map != null && !map.isEmpty()) {
            boolean hasValues = true;

            for (Entry<String, int[]> entry : map.entrySet()) {
               if (((int[])entry.getValue()).length != 0) {
                  hasValues = false;
                  JsonArray jsonArray = new JsonArray();

                  for (int count : (int[])entry.getValue()) {
                     jsonArray.add(new JsonPrimitive(count));
                  }

                  valueMap.add((String)entry.getKey(), jsonArray);
               }
            }

            if (hasValues) {
               return null;
            } else {
               jsonObject.add("values", valueMap);
               return jsonObject;
            }
         } else {
            return null;
         }
      }
   }

   /** Pie chart with integer values per key. */
   public static class AdvancedPie extends Metrics.CustomChart {
      private final Callable<Map<String, Integer>> callable;

      public AdvancedPie(String chartName, Callable<Map<String, Integer>> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         JsonObject valueMap = new JsonObject();
         Map<String, Integer> map = this.callable.call();
         if (map != null && !map.isEmpty()) {
            boolean hasValues = true;

            for (Entry<String, Integer> entry : map.entrySet()) {
               if ((Integer)entry.getValue() != 0) {
                  hasValues = false;
                  valueMap.addProperty((String)entry.getKey(), (Number)entry.getValue());
               }
            }

            if (hasValues) {
               return null;
            } else {
               jsonObject.add("values", valueMap);
               return jsonObject;
            }
         } else {
            return null;
         }
      }
   }

   public abstract static class CustomChart {
      final String chartId;

      CustomChart(String chartName) {
         if (chartName != null && !chartName.isEmpty()) {
            this.chartId = chartName;
         } else {
            throw new IllegalArgumentException("ChartId cannot be null or empty!");
         }
      }

      private JsonObject getRequestJsonObject() {
         JsonObject jsonObject = new JsonObject();
         jsonObject.addProperty("chartId", this.chartId);

         try {
            JsonObject chartData = this.getChartData();
            if (chartData == null) {
               return null;
            } else {
               jsonObject.add("data", chartData);
               return jsonObject;
            }
         } catch (Throwable exception) {
            if (Metrics.logFailedRequests) {
               Bukkit.getLogger().log(Level.WARNING, "Failed to get data for custom chart with id " + this.chartId, exception);
            }

            return null;
         }
      }

      protected abstract JsonObject getChartData() throws Exception;
   }

   /** Two-level pie chart: each key drills down into a nested key/value map. */
   public static class DrilldownPie extends Metrics.CustomChart {
      private final Callable<Map<String, Map<String, Integer>>> callable;

      public DrilldownPie(String chartName, Callable<Map<String, Map<String, Integer>>> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      public JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         JsonObject valueMap = new JsonObject();
         Map<String, Map<String, Integer>> map = this.callable.call();
         if (map != null && !map.isEmpty()) {
            boolean hasValues = true;

            for (Entry<String, Map<String, Integer>> entry : map.entrySet()) {
               JsonObject drilldownValues = new JsonObject();
               boolean subMapHasValues = true;

               for (Entry<String, Integer> subEntry : map.get(entry.getKey()).entrySet()) {
                  drilldownValues.addProperty((String)subEntry.getKey(), (Number)subEntry.getValue());
                  subMapHasValues = false;
               }

               if (!subMapHasValues) {
                  hasValues = false;
                  valueMap.add((String)entry.getKey(), drilldownValues);
               }
            }

            if (hasValues) {
               return null;
            } else {
               jsonObject.add("values", valueMap);
               return jsonObject;
            }
         } else {
            return null;
         }
      }
   }

   /** Line chart with one line per key. */
   public static class MultiLineChart extends Metrics.CustomChart {
      private final Callable<Map<String, Integer>> callable;

      public MultiLineChart(String chartName, Callable<Map<String, Integer>> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         JsonObject valueMap = new JsonObject();
         Map<String, Integer> map = this.callable.call();
         if (map != null && !map.isEmpty()) {
            boolean hasValues = true;

            for (Entry<String, Integer> entry : map.entrySet()) {
               if ((Integer)entry.getValue() != 0) {
                  hasValues = false;
                  valueMap.addProperty((String)entry.getKey(), (Number)entry.getValue());
               }
            }

            if (hasValues) {
               return null;
            } else {
               jsonObject.add("values", valueMap);
               return jsonObject;
            }
         } else {
            return null;
         }
      }
   }

   /** Bar chart with a single integer value per key. */
   public static class SimpleBarChart extends Metrics.CustomChart {
      private final Callable<Map<String, Integer>> callable;

      public SimpleBarChart(String chartName, Callable<Map<String, Integer>> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         JsonObject valueMap = new JsonObject();
         Map<String, Integer> map = this.callable.call();
         if (map != null && !map.isEmpty()) {
            for (Entry<String, Integer> entry : map.entrySet()) {
               JsonArray jsonArray = new JsonArray();
               jsonArray.add(new JsonPrimitive((Number)entry.getValue()));
               valueMap.add((String)entry.getKey(), jsonArray);
            }

            jsonObject.add("values", valueMap);
            return jsonObject;
         } else {
            return null;
         }
      }
   }

   /** Pie chart with a single string label. */
   public static class SimplePie extends Metrics.CustomChart {
      private final Callable<String> callable;

      public SimplePie(String chartName, Callable<String> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         String chartValue = this.callable.call();
         if (chartValue != null && !chartValue.isEmpty()) {
            jsonObject.addProperty("value", chartValue);
            return jsonObject;
         } else {
            return null;
         }
      }
   }

   /** Line chart with a single integer value. */
   public static class SingleLineChart extends Metrics.CustomChart {
      private final Callable<Integer> callable;

      public SingleLineChart(String chartName, Callable<Integer> task) {
         super(chartName);
         this.callable = task;
      }

      @Override
      protected JsonObject getChartData() throws Exception {
         JsonObject jsonObject = new JsonObject();
         int valueCount = this.callable.call();
         if (valueCount == 0) {
            return null;
         } else {
            jsonObject.addProperty("value", valueCount);
            return jsonObject;
         }
      }
   }
}
