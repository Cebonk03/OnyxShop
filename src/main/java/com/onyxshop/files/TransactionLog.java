package com.onyxshop.files;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.stream.Stream;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import com.onyxshop.OnyxShop;
import com.onyxshop.database.SQLBatch;
import com.onyxshop.database.SQLQueries;
import com.onyxshop.database.queries.TransactionQuery;
import com.onyxshop.methodes.SendMessage;
import com.onyxshop.objects.ShopItem;
import com.onyxshop.util.EcoType;
import com.onyxshop.util.JsonUtil;
import com.onyxshop.util.Transaction;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.ParseException;

/**
 * Transaction audit log. Recent entries are kept in a volatile in-memory cache and written through
 * a {@link com.onyxshop.database.SQLBatchQueue}; reads may snapshot the cache from async report/export tasks while the
 * server thread appends. JSON export is produced by {@link #exportLogs()}.
 */
public class TransactionLog {
   private File file;
   private TransactionLog.Database db;
   private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
   private static final Gson GSON = new Gson();
   private final ArrayList<String> cache = new ArrayList<>();
   private final Object cacheLock = new Object();
   private final Object transactionLock = new Object();
   private final OnyxShop plugin;
   private volatile List<TransactionLog.SimpleTransaction> TRANSACTION_CACHE;
   private boolean pruneStarted;

   public TransactionLog(OnyxShop plugin) {
      this.plugin = plugin;
   }

   /** Initialises the log file and database binding; callers may re-run it during reload. */
   public boolean setup() {
      if (this.db != null) {
         this.saveUnsaved();
      }

      this.file = new File(this.plugin.getDataFolder(), "transaction-log.txt");
      if (!this.file.exists()) {
         try {
            this.file.createNewFile();
         } catch (IOException exception) {
            SendMessage.errorMessage("Failed to create the transactions log file");
            return false;
         }
      }

      try {
         this.db = new TransactionLog.Database();
         this.startPruneTask();
         return true;
      } catch (IOException exception) {
         SendMessage.warnMessage("Failed to create transaction directory...");
         return false;
      }
   }

   private void startPruneTask() {
      if (this.pruneStarted) {
         return;
      }

      this.pruneStarted = true;
      this.plugin.runTaskAsyncTimer(() -> {
         if (this.plugin.getProviderManager().getDatabase() == null) {
            return;
         }

         try {
            long cutoff = System.currentTimeMillis()
               - ConfigManager.getDuration("database-cleanup.remove-transaction-data-after", "6mo");
            this.plugin.getProviderManager().getDatabase().removeExpiredTransactions(cutoff);
         } catch (SQLException exception) {
            SendMessage.errorMessage("Failed to prune expired transaction log rows: " + exception.getMessage());
            exception.printStackTrace();
         }
      }, 20L * 60L * 60L * 24L, 20L * 60L * 60L * 24L);
   }

   /** Appends a free-form debug line to the pending text cache flushed by {@link #saveUnsaved()}. */
   public void log(String message) {
      synchronized (this.cacheLock) {
         this.cache.add("[" + LocalDateTime.now().format(DATE_FORMAT) + "] - " + message);
      }
   }

   public void log(UUID uniqueId, ShopItem shopItem, Map<EcoType, Double> priceTotals, int amount, Transaction.Mode mode, Transaction.Type type) {
      this.db.cacheSingle(uniqueId.toString(), shopItem.getItemPath(), GSON.toJson(priceTotals), amount, type, mode);
      this.cacheTransaction(new TransactionLog.SimpleTransaction(Instant.now().toEpochMilli(), uniqueId.toString(), shopItem.getItemPath(), amount, mode.name()));
   }

   public void log(UUID uniqueId, Map<ShopItem, Integer> items, Map<EcoType, Double> totalPrices, int amount, Transaction.Mode mode, Transaction.Type type) {
      String itemsJson = GSON
         .toJson(items.entrySet().stream().map(element -> new TransactionLog.Item((Entry<ShopItem, Integer>)element)).collect(Collectors.toList()));
      String pricesJson = GSON.toJson(totalPrices);
      this.db.cacheMultiple(uniqueId.toString(), itemsJson, pricesJson, amount, type, mode);
      long timestamp = Instant.now().toEpochMilli();

      for (Entry entry : items.entrySet()) {
         this.cacheTransaction(
            new TransactionLog.SimpleTransaction(timestamp, uniqueId.toString(), ((ShopItem)entry.getKey()).getItemPath(), (Integer)entry.getValue(), mode.name())
         );
      }
   }

   private void cacheTransaction(TransactionLog.SimpleTransaction transaction) {
      synchronized (this.transactionLock) {
         if (this.TRANSACTION_CACHE != null) {
            this.TRANSACTION_CACHE.add(transaction);
         }
      }
   }

   /** Returns a snapshot of cached transactions matching the time frame and buy/sell action. */
   public Collection<TransactionLog.SimpleTransaction> getTransactions(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode) {
      long[] timeFrameRange = this.getTimeFrameRange(timeFrame);
      List<TransactionLog.SimpleTransaction> snapshot;
      synchronized (this.transactionLock) {
         if (this.TRANSACTION_CACHE == null) {
            return Collections.emptyList();
         }

         snapshot = new ArrayList<>(this.TRANSACTION_CACHE);
      }

      return snapshot
         .stream()
         .filter(element -> element.action == mode && element.date >= timeFrameRange[0] && element.date <= timeFrameRange[1])
         .collect(Collectors.toList());
   }

   private long[] getTimeFrameRange(TransactionLog.TimeFrame timeFrame) {
      long time = Instant.now().toEpochMilli();
      if (timeFrame == TransactionLog.TimeFrame.MONTH) {
         return new long[]{time - TimeUnit.DAYS.toMillis(30L), time};
      } else if (timeFrame == TransactionLog.TimeFrame.WEEK) {
         return new long[]{time - TimeUnit.DAYS.toMillis(7L), time};
      } else {
         long dayMillis = TimeUnit.DAYS.toMillis(1L);
         long startOfDay = this.getStartOfDay();
         return new long[]{startOfDay, startOfDay + dayMillis};
      }
   }

   private long getStartOfDay() {
      LocalDateTime localDateTime = LocalDateTime.now();
      LocalDateTime startOfDayDateTime = localDateTime.toLocalDate().atTime(LocalTime.MIN);
      Instant instant = startOfDayDateTime.atZone(ZoneId.systemDefault()).toInstant();
      return instant.toEpochMilli();
   }

   private void save() {
      synchronized (this.cacheLock) {
         if (!this.cache.isEmpty()) {
            try {
               Files.write(this.file.toPath(), this.cache, StandardOpenOption.APPEND);
               this.cache.clear();
            } catch (IOException exception) {
               SendMessage.errorMessage("Failed to create the transactions log file");
            }
         }
      }
   }

   /** Flushes both the batch queue and the free-form text cache. */
   public void saveUnsaved() {
      if (this.db != null) {
         this.db.saveUnsaved();
      }

      this.save();
   }

   /** Lazily warms {@code TRANSACTION_CACHE} from the database; concurrent callers see one load. */
   public void loadCache() {
      synchronized (this.transactionLock) {
         if (this.TRANSACTION_CACHE != null) {
            return;
         }
      }

      this.saveUnsaved();

      try {
         List<TransactionLog.SimpleTransaction> loaded = this.db.getAllSimple();
         synchronized (this.transactionLock) {
            if (this.TRANSACTION_CACHE == null) {
               this.TRANSACTION_CACHE = new ArrayList<>(loaded);
            }
         }
      } catch (Exception exception) {
         SendMessage.warnMessage("A unknown error occurred while loading transaction cache from database:\n" + this.stackTraceToString(exception));
      }
   }

   /** Builds the JSON payload consumed by the transaction web exporter. */
   public String exportLogs() {
      this.loadCache();
      ArrayList transactions = this.plugin.getTransactionLog().retrieveAllTransactions();
      Gson gson = GSON;
      StringBuilder builder = new StringBuilder();
      builder.append("{\"generalStats\":" + gson.toJson(new TransactionLog.GeneralStats(transactions)) + "},");
      StringBuilder topPlayersBuilder = new StringBuilder();
      topPlayersBuilder.append("{\"topPlayers\":[{\"PBM\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.MONTH, Transaction.Mode.BUY)) + "},");
      topPlayersBuilder.append("{\"PBW\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.WEEK, Transaction.Mode.BUY)) + "},");
      topPlayersBuilder.append("{\"PBD\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.DAY, Transaction.Mode.BUY)) + "},");
      topPlayersBuilder.append("{\"PSM\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.MONTH, Transaction.Mode.SELL)) + "},");
      topPlayersBuilder.append("{\"PSW\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.WEEK, Transaction.Mode.SELL)) + "},");
      topPlayersBuilder.append("{\"PSD\":" + gson.toJson(this.getTopThreePlayers(TransactionLog.TimeFrame.DAY, Transaction.Mode.SELL)) + "}]},");
      StringBuilder topItemsBuilder = new StringBuilder();
      topItemsBuilder.append("{\"topItems\":[{\"IBM\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.MONTH, Transaction.Mode.BUY, true)) + "},");
      topItemsBuilder.append("{\"IBW\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.WEEK, Transaction.Mode.BUY, true)) + "},");
      topItemsBuilder.append("{\"IBD\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.DAY, Transaction.Mode.BUY, true)) + "},");
      topItemsBuilder.append("{\"ISM\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.MONTH, Transaction.Mode.SELL, true)) + "},");
      topItemsBuilder.append("{\"ISW\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.WEEK, Transaction.Mode.SELL, true)) + "},");
      topItemsBuilder.append("{\"ISD\":" + gson.toJson(this.getTopThreeItems(TransactionLog.TimeFrame.DAY, Transaction.Mode.SELL, true)) + "}]}");
      String serializedTransactions = gson.toJson(transactions, ArrayList.class);
      return "{\"stats\":["
         + builder
         + topPlayersBuilder
         + topItemsBuilder
         + "],\"dates\":"
         + this.buildLoadedMonths(transactions)
         + ",\"logs\":"
         + serializedTransactions
         + "}";
   }

   /**
    * Distinct {@code month/year} labels present in the exported rows, newest first. The exporter
    * used to advertise only the month the log was constructed in, which hid older rows that the
    * payload actually contained.
    */
   private String buildLoadedMonths(ArrayList transactions) {
      Calendar calendar = Calendar.getInstance();
      Set<String> months = new LinkedHashSet<>();

      for (Object element : transactions) {
         if (element instanceof TransactionLog.AdvancedTransaction) {
            calendar.setTimeInMillis(((TransactionLog.AdvancedTransaction)element).date);
            months.add((calendar.get(2) + 1) + "/" + calendar.get(1));
         }
      }

      StringBuilder dates = new StringBuilder("[");
      Iterator<String> iterator = months.iterator();

      while (iterator.hasNext()) {
         dates.append('"').append(iterator.next()).append('"');
         if (iterator.hasNext()) {
            dates.append(", ");
         }
      }

      return dates.append(']').toString();
   }

   private List<TransactionLog.SimplePrice> getCashFlow(ArrayList<TransactionLog.AdvancedTransaction> advancedTransactions, Transaction.Mode mode) {
      Map<String, Double> map = advancedTransactions.stream()
         .filter(element -> element.action == mode)
         .flatMap(element -> element.prices.stream())
         .collect(Collectors.groupingBy(TransactionLog.Price::getEcoType, Collectors.summingDouble(TransactionLog.Price::getAmount)));
      ArrayList cashFlow = new ArrayList();

      for (String key : map.keySet()) {
         String price = this.plugin.formatNullablePrice(key, (Double)map.get(key));
         if (price != null) {
            cashFlow.add(new TransactionLog.SimplePrice(this.formatHTMLColors(price)));
         }
      }

      return cashFlow;
   }

   /** Returns up to ten players with the highest transaction amounts in the time frame. */
   public ArrayList<TransactionLog.TopPlayer> getTopThreePlayers(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode) {
      HashMap<UUID, Integer> map = new HashMap<>();

      for (TransactionLog.SimpleTransaction simpleTransaction : this.getTransactions(timeFrame, mode)) {
         UUID uniqueId = simpleTransaction.uuid;
         int amount = simpleTransaction.amount;
         map.put(uniqueId, map.getOrDefault(uniqueId, 0) + amount);
      }

      ArrayList sortedPlayers = new ArrayList(map.entrySet());
      sortedPlayers.sort(Entry.comparingByValue().reversed());
      ArrayList topPlayers = new ArrayList();

      for (int index = 0; index < 10; index++) {
         try {
            Entry entry = (Entry)sortedPlayers.get(index);
            topPlayers.add(new TransactionLog.TopPlayer((UUID)entry.getKey(), (Integer)entry.getValue()));
         } catch (IndexOutOfBoundsException exception) {
            break;
         }
      }

      return topPlayers;
   }

   public ArrayList<TransactionLog.TopItem> getTopThreeItems(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode) {
      return this.getTopThreeItems(timeFrame, mode, false);
   }

   private ArrayList<TransactionLog.TopItem> getTopThreeItems(TransactionLog.TimeFrame timeFrame, Transaction.Mode mode, boolean formatDisplayName) {
      HashMap<String, Integer> map = new HashMap<>();

      for (TransactionLog.SimpleTransaction simpleTransaction : this.getTransactions(timeFrame, mode)) {
         String itemId = simpleTransaction.itemPath;
         int amount = simpleTransaction.amount;
         map.put(itemId, map.getOrDefault(itemId, 0) + amount);
      }

      ArrayList sortedItems = new ArrayList(map.entrySet());
      sortedItems.sort(Entry.comparingByValue().reversed());
      ArrayList topItems = new ArrayList();

      for (int index = 0; index < 10; index++) {
         try {
            Entry entry = (Entry)sortedItems.get(index);
            topItems.add(new TransactionLog.TopItem((String)entry.getKey(), (Integer)entry.getValue(), formatDisplayName));
         } catch (IndexOutOfBoundsException exception) {
            break;
         }
      }

      return topItems;
   }

   /** Sums sold/bought amounts for an item (optionally one sub-path) and an optional player. */
   public int getItemTransactions(Transaction.Mode mode, TransactionLog.TimeFrame timeFrame, String itemId, String subItemPath, UUID uniqueId) {
      long[] timeFrameRange = this.getTimeFrameRange(timeFrame);
      List<TransactionLog.SimpleTransaction> snapshot;
      synchronized (this.transactionLock) {
         if (this.TRANSACTION_CACHE == null) {
            return 0;
         }

         snapshot = new ArrayList<>(this.TRANSACTION_CACHE);
      }

      int totalSold = 0;

      for (TransactionLog.SimpleTransaction simpleTransaction : snapshot) {
         if (simpleTransaction.action == mode
            && simpleTransaction.date >= timeFrameRange[0]
            && simpleTransaction.date <= timeFrameRange[1]
            && (uniqueId == null || simpleTransaction.uuid.equals(uniqueId))
            && (itemId == null || (subItemPath == null ? simpleTransaction.itemPath.startsWith(itemId + ".") : simpleTransaction.itemPath.equals(itemId + "." + subItemPath)))) {
            totalSold += simpleTransaction.amount;
         }
      }

      return totalSold;
   }

   /** Loads every stored transaction, newest first. */
   public ArrayList<TransactionLog.AdvancedTransaction> retrieveAllTransactions() {
      ArrayList transactions = new ArrayList();

      for (TransactionLog.SimpleMonth simpleMonth : this.db.getAllLoaded()) {
         try {
            transactions.addAll(this.db.getAllAdvanced(simpleMonth));
         } catch (Exception exception) {
            SendMessage.warnMessage("Failed to retrieve logged transactions from " + simpleMonth.month + "/" + simpleMonth.year);
            exception.printStackTrace();
         }
      }

      Collections.sort(transactions, new Comparator<TransactionLog.AdvancedTransaction>() {
         public int compare(TransactionLog.AdvancedTransaction advancedTransaction, TransactionLog.AdvancedTransaction otherTransaction) {
            return Long.compare(otherTransaction.date, advancedTransaction.date);
         }
      });
      return transactions;
   }

   private String stackTraceToString(Exception exception) {
      StringWriter stringWriter = new StringWriter();
      PrintWriter printWriter = new PrintWriter(stringWriter);
      exception.printStackTrace(printWriter);
      return stringWriter.toString();
   }

   private String formatHTMLColors(String legacyText) {
      StringBuilder builder = new StringBuilder();
      TransactionLog.Line line = new TransactionLog.Line();
      TransactionLog.Color color = new TransactionLog.Color();
      TransactionLog.Format format = new TransactionLog.Format();
      boolean hasFormatting = false;

      try {
         for (int index = 0; index < legacyText.length(); index++) {
            char character = legacyText.charAt(index);
            if (character == 167) {
               char colorChar = legacyText.charAt(index + 1);
               if (colorChar == 'x' && legacyText.charAt(index + 8) == 167) {
                  if (!color.c.isEmpty()) {
                     if (!format.start.isEmpty()) {
                        builder.append(format.complete(line.get()));
                     } else {
                        builder.append(line.get());
                     }

                     builder.append(color.get());
                  }

                  builder.append("<a style=\"color:" + this.getRGB(legacyText, index) + "\">");
                  color.c = "</a>";
                  index += 13;
               } else {
                  ChatColor chatColor = ChatColor.getByChar(colorChar);
                  if (chatColor != null) {
                     if (chatColor.isColor()) {
                        if (!color.c.isEmpty()) {
                           if (!format.start.isEmpty()) {
                              builder.append(format.complete(line.get()));
                           } else {
                              builder.append(line.get());
                           }

                           builder.append(color.get());
                        }

                        builder.append("<a style=\"color:" + chatColor.name().toLowerCase(Locale.ROOT).replace("_", "") + "\">");
                        color.c = "</a>";
                        index++;
                     } else if (chatColor.isFormat()) {
                        String formatTag = this.getFormat(chatColor);
                        if (formatTag != null) {
                           if (!format.start.isEmpty()) {
                              builder.append(format.complete(line.get()));
                           } else {
                              builder.append(line.get());
                           }

                           format.start = format.start + "<" + formatTag + ">";
                           format.ending = "</" + formatTag + ">" + format.ending;
                           index++;
                        } else {
                           line.text = line.text + character;
                        }
                     } else if (chatColor == ChatColor.RESET) {
                        this.closeElement(builder, color, format, line);
                        index++;
                     }
                  }
               }
            } else {
               line.text = line.text + character;
            }
         }

         if (!format.start.isEmpty()) {
            builder.append(format.complete(line.get()));
         } else {
            builder.append(line.get());
         }

         if (!color.c.isEmpty()) {
            builder.append(color.get());
         }
      } catch (IndexOutOfBoundsException exception) {
      }

      return builder.toString();
   }

   private void closeElement(StringBuilder builder, TransactionLog.Color color, TransactionLog.Format format, TransactionLog.Line line) {
      if (!color.c.isEmpty()) {
         if (!format.start.isEmpty()) {
            builder.append(format.complete(line.get()));
         } else {
            builder.append(line.get());
         }

         builder.append(color.get());
      } else {
         if (!format.start.isEmpty()) {
            builder.append(format.complete(line.get()));
         } else {
            builder.append(line.get());
         }

         builder.append(line.get());
      }
   }

   private String getFormat(ChatColor chatColor) {
      switch (chatColor) {
         case ITALIC:
            return "i";
         case BOLD:
            return "b";
         case STRIKETHROUGH:
            return "del";
         case UNDERLINE:
            return "u";
         default:
            return null;
      }
   }

   private String getRGB(String coloredText, int startIndex) {
      return coloredText.substring(startIndex, startIndex + 14).replace("§", "").replace("x", "#");
   }

   private ArrayList<TransactionLog.Price> deserializePrices(String price) {
      JsonObject jsonObject = (JsonObject)GSON.fromJson(price, JsonObject.class);
      return jsonObject.entrySet()
         .stream()
         .map(entry -> new TransactionLog.Price((String)entry.getKey(), Double.parseDouble(((JsonElement)entry.getValue()).getAsString())))
         .collect(Collectors.toCollection(ArrayList::new));
   }

   private List<TransactionLog.MultipleItem> deserializeItems(String itemId) {
      try {
         JSONArray jsonArray = JsonUtil.parseArray(itemId);
         return ((Stream<Object>)jsonArray.stream()).map(element -> {
            try {
               JSONObject jsonObject = JsonUtil.parseJson(element.toString());
               return new TransactionLog.MultipleItem(Integer.valueOf(jsonObject.get("amount").toString()), jsonObject.get("itemPath").toString());
            } catch (ParseException exception) {
               SendMessage.warnMessage("Failed to parse item '" + itemId + "' for transaction, skipping...");
               exception.printStackTrace();
               return new TransactionLog.MultipleItem(0, "unknown");
            }
         }).collect(Collectors.toList());
      } catch (ParseException exception) {
         SendMessage.errorMessage("Failed to parse item(s) '" + itemId + "' for transaction, skipping...");
         exception.printStackTrace();
         return null;
      }
   }

   /** Full transaction record including the item/price JSON payload. */
   public final class AdvancedTransaction {
      public final long date;
      public final TransactionLog.Player player;
      public final Object items;
      public final ArrayList<TransactionLog.Price> prices;
      public final int amount;
      public final Transaction.Mode action;
      public final String type;

      public AdvancedTransaction(
         long timestamp, String playerUuid, Object items, ArrayList<TransactionLog.Price> prices, int amount, String actionName, String baseType
      ) {
         this.date = timestamp;
         this.player = TransactionLog.this.new Player(UUID.fromString(playerUuid));
         this.items = items;
         this.prices = prices;
         this.amount = amount;
         this.action = Transaction.Mode.valueOf(actionName);
         this.type = baseType;
      }
   }

   /** Small stateful accumulator used while converting legacy color codes to HTML tags. */
   private final class Color {
      String c = "";

      public Color() {
      }

      public String get() {
         String c = this.c;
         this.c = "";
         return c;
      }

      public void addColor(String prefix) {
         this.c = prefix + this.c;
      }
   }

   /** SQL-batch-backed storage for the current month's transactions (legacy monthly table layout). */
   private class Database {
      private final TransactionLog.SimpleMonth month = new TransactionLog.SimpleMonth(
         Calendar.getInstance().get(2) + 1, Calendar.getInstance().get(1)
      );
      private SQLBatch sqlBatch;
      private com.onyxshop.database.Database batchDatabase;
      private boolean warnedNoDatabase;

      /**
       * Resolves the batch writer against the current provider database, rebuilding it when the
       * provider swaps databases (for example on {@code /sreload}). Returns {@code null} while no
       * database exists, so callers must skip the write instead of capturing a null reference.
       */
      private synchronized SQLBatch batch() {
         com.onyxshop.database.Database database = TransactionLog.this.plugin.getProviderManager().getDatabase();
         if (database == null) {
            if (!this.warnedNoDatabase) {
               this.warnedNoDatabase = true;
               SendMessage.warnMessage("Transaction log database is not ready yet; transaction rows are dropped until it is");
            }

            return null;
         }

         if (this.sqlBatch == null || this.batchDatabase != database) {
            this.warnedNoDatabase = false;
            this.sqlBatch = new SQLBatch(TransactionLog.this.plugin, database, SQLBatch.Type.TRANSACTION);
            this.batchDatabase = database;
         }

         return this.sqlBatch;
      }

      public List<TransactionLog.SimpleMonth> getAllLoaded() {
         return Collections.singletonList(this.month);
      }

      public Database() throws IOException {
      }

      public boolean connect() {
         return true;
      }

      private void cacheSingle(String playerId, String itemPath, String pricesJson, int amount, Transaction.Type type, Transaction.Mode mode) {
         JsonObject data = new JsonObject();
         data.addProperty("item", itemPath);
         data.addProperty("prices", pricesJson);
         this.save(playerId, data.toString(), amount, type, mode);
      }

      private void cacheMultiple(String playerId, String itemsJson, String pricesJson, int amount, Transaction.Type type, Transaction.Mode mode) {
         JsonObject data = new JsonObject();
         data.addProperty("items", itemsJson);
         data.addProperty("prices", pricesJson);
         this.save(playerId, data.toString(), amount, type, mode);
      }

      private void save(String playerId, String dataJson, int amount, Transaction.Type type, Transaction.Mode mode) {
         SQLBatch sqlBatch = this.batch();
         if (sqlBatch == null) {
            return;
         }

         sqlBatch.addQuery(
            new TransactionQuery(
               System.currentTimeMillis(),
               playerId,
               dataJson,
               amount,
               mode.name(),
               type.enumName(),
               // The method column is a write-only duplicate of type kept for schema compatibility
               // with existing pre-release tables; nothing reads it back.
               type.enumName()
            )
         );
      }

      private ArrayList<TransactionLog.SimpleTransaction> getAllSimple() throws SQLException {
         SQLBatch sqlBatch = this.batch();
         if (sqlBatch != null) {
            sqlBatch.drain();
         }

         com.onyxshop.database.Database database = TransactionLog.this.plugin.getProviderManager().getDatabase();
         ArrayList<TransactionLog.SimpleTransaction> simpleTransactions = new ArrayList<>();
         if (database == null) {
            return simpleTransactions;
         }

         for (com.onyxshop.objects.TransactionEntry entry : database.loadTransactions(0L, Long.MAX_VALUE)) {
            JsonObject data = new JsonParser().parse(entry.dataJson).getAsJsonObject();
            if (data.has("item")) {
               simpleTransactions.add(
                  TransactionLog.this.new SimpleTransaction(
                     entry.date, entry.playerUUID, data.get("item").getAsString(), entry.amount, entry.action
                  )
               );
            } else if (data.has("items")) {
               for (TransactionLog.Item item : (TransactionLog.Item[])GSON.fromJson(data.get("items").getAsString(), TransactionLog.Item[].class)) {
                  simpleTransactions.add(TransactionLog.this.new SimpleTransaction(entry.date, entry.playerUUID, item.itemPath, item.amount, entry.action));
               }
            }
         }

         return simpleTransactions;
      }

      private ArrayList<TransactionLog.AdvancedTransaction> getAllAdvanced(TransactionLog.SimpleMonth simpleMonth) throws SQLException {
         SQLBatch sqlBatch = this.batch();
         if (sqlBatch != null) {
            sqlBatch.drain();
         }

         com.onyxshop.database.Database database = TransactionLog.this.plugin.getProviderManager().getDatabase();
         ArrayList<TransactionLog.AdvancedTransaction> advancedTransactions = new ArrayList<>();
         if (database == null) {
            return advancedTransactions;
         }

         for (com.onyxshop.objects.TransactionEntry entry : database.loadTransactions(0L, Long.MAX_VALUE)) {
            JsonObject data = new JsonParser().parse(entry.dataJson).getAsJsonObject();
            Object items = data.has("items")
               ? TransactionLog.this.deserializeItems(data.get("items").getAsString())
               : TransactionLog.this.new SingleItem(data.get("item").getAsString(), true);
            advancedTransactions.add(
               TransactionLog.this.new AdvancedTransaction(
                  entry.date,
                  entry.playerUUID,
                  items,
                  TransactionLog.this.deserializePrices(data.get("prices").getAsString()),
                  entry.amount,
                  entry.action,
                  entry.type
               )
            );
         }

         return advancedTransactions;
      }

      private void saveUnsaved() {
         SQLBatch sqlBatch = this.batch();
         if (sqlBatch != null) {
            sqlBatch.drain();
         }
      }
   }

   /** Accumulates open legacy formatting tags while {@link #formatHTMLColors(String)} walks text. */
   private final class Format {
      String start = "";
      String ending = "";

      public Format() {
      }

      public String complete(String content) {
         String result = this.start + content + this.ending;
         this.start = "";
         this.ending = "";
         return result;
      }
   }

   /** Aggregated transaction counts and cash-flow totals for the exporter. */
   public final class GeneralStats {
      int transactions;
      List<TransactionLog.SimplePrice> cashIn;
      List<TransactionLog.SimplePrice> cashOut;

      public GeneralStats(ArrayList<TransactionLog.AdvancedTransaction> advancedTransactions) {
         this.transactions = advancedTransactions.size();
         this.cashIn = TransactionLog.this.getCashFlow(advancedTransactions, Transaction.Mode.BUY);
         this.cashOut = TransactionLog.this.getCashFlow(advancedTransactions, Transaction.Mode.SELL);
      }
   }

   /** Serialized item/amount pair used in multi-item transaction payloads. */
   private class Item {
      private int amount;
      private String itemPath;

      public Item(Entry<ShopItem, Integer> entry) {
         this.amount = (Integer)entry.getValue();
         this.itemPath = ((ShopItem)entry.getKey()).getItemPath();
      }
   }

   /** Mutable text buffer for the current line while converting legacy colors to HTML. */
   private final class Line {
      String text = "";

      public Line() {
      }

      public String get() {
         String content = this.text;
         this.text = "";
         return content;
      }
   }

   /** Display representation of one item inside a multi-item transaction. */
   public final class MultipleItem {
      int amount;
      String name;
      String item;
      Material mat;

      public MultipleItem(int amount, String itemId) {
         this.amount = amount;

         try {
            ShopItem shopItem = TransactionLog.this.plugin.getShopItem(itemId);
            this.name = TransactionLog.this.formatHTMLColors(shopItem.getDisplayname());
            this.mat = shopItem.getItemToGive().getType();
         } catch (NullPointerException exception) {
            this.name = "Unknown item";
            this.mat = Material.BARRIER;
         }

         this.item = itemId;
      }
   }

   /** Player identity with a resolved display name for reports. */
   public final class Player {
      public String name;
      UUID uuid;

      public Player(UUID playerId) {
         try {
            this.name = Bukkit.getOfflinePlayer(playerId).getName();
         } catch (NullPointerException exception) {
            this.name = "Unknown";
         }

         this.uuid = playerId;
      }
   }

   /** One currency amount plus its formatted display string. */
   public final class Price {
      String formatted;
      String ecoType;
      double amount;

      public Price(String price, Double amount) {
         try {
            this.formatted = TransactionLog.this.formatHTMLColors(
               TransactionLog.this.plugin.formatPrice(TransactionLog.this.plugin.getEcoHandler().getLoaded(price), amount)
            );
         } catch (NullPointerException exception) {
            this.formatted = amount + " " + price;
         }

         this.amount = amount;
         this.ecoType = price;
      }

      public String getEcoType() {
         return this.ecoType;
      }

      public double getAmount() {
         return this.amount;
      }
   }

   /** A year/month bucket, comparable in chronological order. */
   public class SimpleMonth implements Comparable<TransactionLog.SimpleMonth> {
      private final int month;
      private final int year;

      public SimpleMonth(String fileName) {
         String monthAndYear = fileName.split("_ITEM_TRANSACTIONS_")[1];
         this.month = Integer.parseInt(monthAndYear.split("_")[0]);
         this.year = Integer.parseInt(monthAndYear.split("_")[1]);
      }

      public SimpleMonth(int month, int year) {
         this.month = month;
         this.year = year;
      }

      public boolean isLaterThen(TransactionLog.SimpleMonth simpleMonth) {
         return this.year > simpleMonth.year || this.year == simpleMonth.year && this.month > simpleMonth.month;
      }

      public boolean isOlderThen(TransactionLog.SimpleMonth simpleMonth) {
         return this.year < simpleMonth.year || this.year == simpleMonth.year && this.month < simpleMonth.month;
      }

      public int compareTo(@NotNull TransactionLog.SimpleMonth simpleMonth) {
         return this.isLaterThen(simpleMonth) ? 1 : (this.isOlderThen(simpleMonth) ? -1 : 0);
      }

      @Override
      public String toString() {
         return this.month + "/" + this.year;
      }

      @Override
      public boolean equals(Object other) {
         if (this == other) {
            return true;
         } else if (other != null && this.getClass() == other.getClass()) {
            TransactionLog.SimpleMonth simpleMonth = (TransactionLog.SimpleMonth)other;
            return this.month == simpleMonth.month && this.year == simpleMonth.year;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.month, this.year);
      }
   }

   /** Preformatted currency string used in cash-flow summaries. */
   private final class SimplePrice {
      String formatted;

      public SimplePrice(String price) {
         this.formatted = price;
      }
   }

   /** Minimal transaction row used for in-memory aggregates and top lists. */
   public final class SimpleTransaction {
      public final long date;
      public final UUID uuid;
      public final int amount;
      public final String itemPath;
      public final Transaction.Mode action;

      public SimpleTransaction(long timestamp, String playerUuid, String itemPath, int amount, String actionName) {
         this.date = timestamp;
         this.uuid = UUID.fromString(playerUuid);
         this.itemPath = itemPath;
         this.amount = amount;
         this.action = Transaction.Mode.valueOf(actionName);
      }
   }

   /** Display representation of an item referenced by a transaction. */
   public final class SingleItem {
      public String name;
      String item;
      Material mat;

      public SingleItem(String itemId, boolean formatDisplayName) {
         try {
            ShopItem shopItem = TransactionLog.this.plugin.getShopItem(itemId);
            this.name = formatDisplayName ? TransactionLog.this.formatHTMLColors(shopItem.getDisplayname()) : shopItem.getDisplayname();
            this.mat = shopItem.getItemToGive().getType();
         } catch (NullPointerException exception) {
            this.name = "Unknown item";
            this.mat = Material.BARRIER;
         }

         this.item = itemId;
      }
   }

   /** Export row grouping single-item and multi-item totals for one month. */
   public class Table {
      public TransactionLog.SimpleMonth date;
      public String single_items;
      public String multiple_items;

      public Table(TransactionLog.SimpleMonth simpleMonth) {
         this.date = simpleMonth;
      }

      public TransactionLog.Table withSingle(String singleItems) {
         this.single_items = singleItems;
         return this;
      }

      public TransactionLog.Table withMultiple(String multipleItems) {
         this.multiple_items = multipleItems;
         return this;
      }
   }

   /** Rolling window used when aggregating cached transactions. */
   public static enum TimeFrame {
      DAY,
      WEEK,
      MONTH;

      private TimeFrame() {
      }
   }

   /** Prepared row waiting in the batch queue; captures the timestamp at construction. */
   private static final class PendingEntry {
      private final String table;
      private final String column;
      private final long date;
      private final String uuid;
      private final String payload;
      private final String prices;
      private final int amount;
      private final String action;
      private final String method;

      private PendingEntry(String tableName, String columnName, String playerUuid, String payloadJson, String pricesJson, int amount, String action, String method) {
         this.table = tableName;
         this.column = columnName;
         this.date = Instant.now().toEpochMilli();
         this.uuid = playerUuid;
         this.payload = payloadJson;
         this.prices = pricesJson;
         this.amount = amount;
         this.action = action;
         this.method = method;
      }
   }

   /** Item plus accumulated amount for top-item listings. */
   public class TopItem {
      public final TransactionLog.SingleItem item;
      public final int amount;

      public TopItem(String itemId, int amount, boolean formatDisplayName) {
         this.item = TransactionLog.this.new SingleItem(itemId, formatDisplayName);
         this.amount = amount;
      }
   }

   /** Player plus accumulated amount for top-player listings. */
   public class TopPlayer {
      public final TransactionLog.Player player;
      public final int amount;

      public TopPlayer(UUID playerId, int amount) {
         this.player = TransactionLog.this.new Player(playerId);
         this.amount = amount;
      }
   }
}
