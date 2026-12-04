package com.onyxshop.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.onyxshop.database.queries.ItemStockQuery;
import com.onyxshop.database.queries.PlayerRestockTimerQuery;
import com.onyxshop.database.queries.PlayerStockQuery;
import com.onyxshop.database.queries.RemovePlayerStockQuery;
import com.onyxshop.database.queries.RemoveStockQuery;
import com.onyxshop.database.queries.TransactionQuery;
import com.onyxshop.database.queries.UpdatePlayerStockQuery;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class SQLQueriesTest {
   @Test
   void saveItemStockRendersPlaceholders() {
      assertEquals(
         "REPLACE INTO itemstock(item, amount) VALUES(?, ?);",
         SQLQueries.SAVE_ITEM_STOCK.init("itemstock")
      );
   }

   @Test
   void savePlayerStockRendersPlaceholders() {
      assertEquals(
         "REPLACE INTO playerstock(item,uuid,amount) VALUES(?, ?, ?);",
         SQLQueries.SAVE_PLAYER_STOCK.init("playerstock")
      );
   }

   @Test
   void restockTemplatesUseExplicitColumnLists() {
      assertEquals(
         "REPLACE INTO itemstock(item, amount, restock) VALUES(?, 0, ?);",
         SQLQueries.SAVE_ITEM_RESTOCK.init("itemstock")
      );
      assertEquals(
         "REPLACE INTO playerstock(item, uuid, amount, restock) VALUES(?, ?, 0, ?);",
         SQLQueries.SAVE_PLAYER_RESTOCK.init("playerstock")
      );
   }

   @Test
   void removePlayerStockRendersAnchoredEscapedLikePattern() {
      assertEquals(
         "DELETE FROM playerstock WHERE (item LIKE ? ESCAPE '!' OR item IS NULL) AND uuid = ?;",
         SQLQueries.REMOVE_PLAYER_STOCK.init("playerstock")
      );
   }

   @Test
   void sectionPatternDoesNotMatchPrefixSiblingsOrWildcards() {
      assertEquals("blocks.%", SQLQueries.sectionPattern("blocks"));
      assertEquals("blocks!_nether.%", SQLQueries.sectionPattern("blocks_nether"));
      assertEquals("a!_b!%c.%", SQLQueries.sectionPattern("a_b%c"));
      assertEquals("%", SQLQueries.sectionPattern(null));
   }

   @Test
   void queryObjectsExposeBoundValuesInPlaceholderOrder() {
      assertEquals(
         "REPLACE INTO itemstock(item, amount) VALUES(?, ?);",
         new ItemStockQuery("Chef's Hat", 1).format("itemstock")
      );
      assertEquals(Arrays.asList("Chef's Hat", 1), new ItemStockQuery("Chef's Hat", 1).getValues());
      assertEquals(
         Arrays.asList("Chef's Hat", "uuid'quote", 1),
         new PlayerStockQuery("Chef's Hat", "uuid'quote", 1).getValues()
      );
      assertEquals(
         Arrays.asList(7, "Chef's Hat"),
         new UpdatePlayerStockQuery("Chef's Hat", 7).getValues()
      );
      assertEquals(
         Collections.singletonList(SQLQueries.sectionPattern("Chef's Hat")),
         new RemoveStockQuery("Chef's Hat").getValues()
      );
      assertEquals(
         Arrays.asList(SQLQueries.sectionPattern("Chef's Hat"), "uuid'quote"),
         new RemovePlayerStockQuery("uuid'quote", "Chef's Hat").getValues()
      );
      assertEquals(
         Arrays.asList("Chef's Hat", "uuid'quote", "17"),
         new PlayerRestockTimerQuery("Chef's Hat", "uuid'quote", 17L).getValues()
      );
      assertEquals(
         "INSERT INTO transaction_log (date,uuid,data,amount,action,type,method) VALUES(?,?,?,?,?,?,?);",
         new TransactionQuery(1L, "uuid'quote", "{}", 2, "SELL", "SELL_ALL", "sellall").format("transaction_log")
      );
      assertEquals(
         Arrays.asList(1L, "uuid'quote", "{}", 2, "SELL", "SELL_ALL", "sellall"),
         new TransactionQuery(1L, "uuid'quote", "{}", 2, "SELL", "SELL_ALL", "sellall").getValues()
      );
      assertNotEquals(
         new TransactionQuery(1L, "uuid", "{}", 1, "SELL", "SELL_ALL", "sellall"),
         new TransactionQuery(1L, "uuid", "{\"item\":\"other\"}", 1, "SELL", "SELL_ALL", "sellall")
      );
   }
}
