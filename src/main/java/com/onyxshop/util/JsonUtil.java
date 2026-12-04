package com.onyxshop.util;

import java.io.IOException;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.ParseException;
import org.json.simple.parser.JSONParser;

/**
 * Thin wrappers over {@code org.json.simple} parsing that return the concrete
 * JSON types the plugin expects, plus unchecked getters for known-value maps.
 * The shared parser instance is not thread-safe; callers should parse on one
 * thread at a time.
 */
public final class JsonUtil {
   private static final JSONParser parser = new JSONParser();

   public JsonUtil() {
   }

   public static JSONObject parseJson(InputStreamReader inputStreamReader) throws ParseException, IOException {
      return (JSONObject)parser.parse(inputStreamReader);
   }

   public static JSONObject parseJson(FileReader fileReader) throws ParseException, IOException {
      return (JSONObject)parser.parse(fileReader);
   }

   public static JSONObject parseJson(String json) throws ParseException {
      return (JSONObject)parser.parse(json);
   }

   public static JSONArray parseArray(List<String> elements) throws ParseException {
      return (JSONArray)parser.parse(elements.toString());
   }

   public static JSONArray parseArray(String json) throws ParseException {
      return (JSONArray)parser.parse(json);
   }

   public static JSONArray parseArray(InputStreamReader inputStreamReader) throws ParseException, IOException {
      return (JSONArray)parser.parse(inputStreamReader);
   }

   public static String getString(JSONObject jsonObject, String key) {
      return (String)jsonObject.get(key);
   }

   public static Long getLong(JSONObject jsonObject, String key) {
      return (Long)jsonObject.get(key);
   }

   public static ArrayList<String> getArray(JSONObject jsonObject, String key) {
      return (ArrayList<String>)jsonObject.get(key);
   }

   public static Map<String, String> getMap(JSONObject jsonObject, String key) {
      return (Map<String, String>)jsonObject.get(key);
   }
}
