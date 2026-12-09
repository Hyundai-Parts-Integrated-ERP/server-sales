package com.allright.serversales.salesorder.client;

import java.util.Optional;

public interface WarehouseClient {

    Optional<String> findSupplyWarehouseCode(String branchCode);
}
