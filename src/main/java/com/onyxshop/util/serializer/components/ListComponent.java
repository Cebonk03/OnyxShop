package com.onyxshop.util.serializer.components;

import java.util.ArrayList;
import org.json.simple.JSONArray;

/**
 * Ordered collection of {@link StringComponent} nodes that serializes to a JSON
 * array. Components are visited in insertion order; no deduplication is
 * performed.
 */
public class ListComponent {
   final ArrayList<StringComponent> components = new ArrayList<>();

   public ListComponent() {
   }

   public void addComponent(StringComponent stringComponent) {
      this.components.add(stringComponent);
   }

   /** Returns the assembled JSON array; safe to call repeatedly. */
   public JSONArray serialize() {
      JSONArray jsonArray = new JSONArray();

      for (StringComponent stringComponent : this.components) {
         jsonArray.add(stringComponent.serialize());
      }

      return jsonArray;
   }
}
