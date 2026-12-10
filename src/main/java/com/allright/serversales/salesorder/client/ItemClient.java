package com.allright.serversales.salesorder.client;

import java.util.Optional;

public interface ItemClient {

    Optional<ItemInfo> findBySku(String sku);
}
