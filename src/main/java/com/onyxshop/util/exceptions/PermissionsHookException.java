package com.onyxshop.util.exceptions;

/** Thrown when the permissions hook cannot be initialized. */
public class PermissionsHookException extends CustomException {
   public PermissionsHookException(String message) {
      super(message);
   }
}
