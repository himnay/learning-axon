package com.learning.axon.shared.events;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** GoF: Observer — published when a cheque book is cancelled because the saga rolls back. */
@Getter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class ChequeBookCancelledEvent {
    private String accountId;
    private String debitCardId;
    private String chequeBookId;
}
