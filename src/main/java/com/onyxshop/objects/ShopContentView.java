package com.onyxshop.objects;

/**
* The subset of a shop inventory the click handler needs to resolve an item click.
* Implemented by the plain shop page and by the carousel menu.
*/
public interface ShopContentView {
   String getSection();

   String getItem(int slot);

   int getPage();

   boolean isDisabledBackButton();
}
