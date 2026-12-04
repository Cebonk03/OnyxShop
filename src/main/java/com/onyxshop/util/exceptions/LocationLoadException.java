package com.onyxshop.util.exceptions;

/** Thrown when a serialized location or world is invalid. */
public class LocationLoadException extends Exception {
   public LocationLoadException(String message) {
      super(message);
   }
}
