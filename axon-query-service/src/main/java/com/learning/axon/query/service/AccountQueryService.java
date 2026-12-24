package com.learning.axon.query.service;

import com.learning.axon.query.entity.AccountEntity;
import com.learning.axon.shared.queries.AccountQuery;

public interface AccountQueryService {

    AccountEntity getAccount(String accountId);

    AccountEntity getAccountDetails(AccountQuery query);
}
