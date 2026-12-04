package com.onyxshop.database;

/**
 * SQL statement templates shared by the database dialects. Templates use {@code %1$s} for the
 * (possibly prefixed) table name; the {@code _PG} variants use PostgreSQL {@code ON CONFLICT}
 * upserts while the base variants rely on SQLite/MySQL {@code REPLACE INTO}.
 */
public enum SQLQueries {
   SAVE_ITEM_STOCK("REPLACE INTO %1$s(item, amount) VALUES(?, ?);"),
   SAVE_PLAYER_STOCK("REPLACE INTO %1$s(item,uuid,amount) VALUES(?, ?, ?);"),
   UPDATE_PLAYER_STOCK("UPDATE %1$s SET amount = ? WHERE item = ?;"),
   REMOVE_STOCK("DELETE FROM %1$s WHERE (item LIKE ? ESCAPE '!' OR item IS NULL);"),
   CLEAR_TABLE("DELETE FROM %1$s;"),
   REMOVE_PLAYER_STOCK("DELETE FROM %1$s WHERE (item LIKE ? ESCAPE '!' OR item IS NULL) AND uuid = ?;"),
   SAVE_ITEM_RESTOCK("REPLACE INTO %1$s(item, amount, restock) VALUES(?, 0, ?);"),
   SAVE_PLAYER_RESTOCK("REPLACE INTO %1$s(item, uuid, amount, restock) VALUES(?, ?, 0, ?);"),
   SAVE_RESTOCK_SCHEDULE("REPLACE INTO %1$s VALUES(?, ?, ?);"),
   SAVE_DYNAMIC_STOCK("REPLACE INTO %1$s VALUES(?, ?);"),
   SAVE_TRANSACTION("INSERT INTO %1$s (date,uuid,data,amount,action,type,method) VALUES(?,?,?,?,?,?,?);"),
   SAVE_TRANSACTION_PG("INSERT INTO %1$s (date,uuid,data,amount,action,type,method) VALUES(?,?,?,?,?,?,?);"),
   SAVE_DYNAMIC_STOCK_PG("INSERT INTO %1$s VALUES(?, ?) ON CONFLICT(item) DO UPDATE SET stock = EXCLUDED.stock;"),
   SAVE_ITEM_STOCK_PG("INSERT INTO %1$s(item, amount) VALUES(?, ?) ON CONFLICT(item) DO UPDATE SET amount = EXCLUDED.amount, restock = NULL;"),
   SAVE_PLAYER_STOCK_PG(
      "INSERT INTO %1$s(item,uuid,amount) VALUES(?, ?, ?) ON CONFLICT(item,uuid) DO UPDATE SET amount = EXCLUDED.amount, restock = NULL;"
   ),
   SAVE_ITEM_RESTOCK_PG(
      "INSERT INTO %1$s(item,amount,restock) VALUES(?, 0, ?) ON CONFLICT(item) DO UPDATE SET amount = EXCLUDED.amount, restock = EXCLUDED.restock;"
   ),
   SAVE_PLAYER_RESTOCK_PG(
      "INSERT INTO %1$s(item,uuid,amount,restock) VALUES(?, ?, 0, ?) ON CONFLICT(item,uuid) DO UPDATE SET amount = EXCLUDED.amount, restock = EXCLUDED.restock;"
   ),
   SAVE_RESTOCK_SCHEDULE_PG("INSERT INTO %1$s(item,mode,restock) VALUES(?,?,?) ON CONFLICT(item,mode) DO UPDATE SET restock = EXCLUDED.restock;");

   private final String query;

   private SQLQueries(String queryTemplate) {
      this.query = queryTemplate;
   }

   /** Formats this template with the given table name (and any literal values). */
   public String init(Object... formatArguments) {
      return String.format(this.query, formatArguments);
   }

   /**
    * LIKE pattern for "every item in this section". The section id is escaped and the match is
    * anchored to "<section>." so resetting "blocks" cannot delete "blocks_nether" or "myblocks".
    */
   public static String sectionPattern(String section) {
      if (section == null) {
         return "%";
      }

      return section.replace("!", "!!").replace("%", "!%").replace("_", "!_") + ".%";
   }

   /**
    * Escapes a string for use inside a single-quoted SQL literal. Kept for the direct admin
    * statements that still build SQL text; the batch path binds values with PreparedStatement.
    */
   public static String escape(String rawValue) {
      if (rawValue == null) {
         return "";
      }

      return rawValue.replace("\\", "\\\\").replace("'", "''");
   }
}
