package com.payflow.integration.authorizer;

import java.math.BigDecimal;
import java.util.UUID;

public interface TransferAuthorizer {

    void authorize(UUID payerId, UUID payeeId, BigDecimal amount);
}
