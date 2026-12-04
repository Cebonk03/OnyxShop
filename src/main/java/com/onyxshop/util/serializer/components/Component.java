package com.onyxshop.util.serializer.components;

/**
 * A node that can emit itself as a JSON-ready object for the text-component
 * serializer. Implementations are immutable or builder-like and may be
 * serialized off the main thread.
 */
public interface Component {
   /** Returns the node's JSON-compatible representation. */
   Object serialize();
}
