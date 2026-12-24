package com.learning.axon.saga.service;

import com.learning.axon.shared.models.AccountCreateRequest;

public interface AccountCommandService {

    String createAccount(AccountCreateRequest request);
}
