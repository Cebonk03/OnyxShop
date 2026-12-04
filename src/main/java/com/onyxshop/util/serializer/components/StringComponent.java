package com.onyxshop.util.serializer.components;

import java.util.ArrayList;
import java.util.HashMap;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

/**
 * A text node with an empty literal {@code "text"} field whose content lives in
 * the {@code extra} component list. Serializes to a JSON object holding
 * {@code text} and {@code extra} entries.
 */
public class StringComponent {
   final String text = "";
   final ArrayList<Component> extra = new ArrayList<>();

   public StringComponent() {
   }

   public void addComponent(Component component) {
      this.extra.add(component);
   }

   /** Returns the live backing list, not a copy; callers must treat it as read-only. */
   public ArrayList<Component> getAll() {
      return this.extra;
   }

   public JSONObject serialize() {
      HashMap jsonFields = new HashMap();
      jsonFields.put("text", "");
      JSONArray jsonArray = new JSONArray();

      for (Component component : this.extra) {
         jsonArray.add(component.serialize());
      }

      jsonFields.put("extra", jsonArray);
      return new JSONObject(jsonFields);
   }
}
