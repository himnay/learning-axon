package com.learning.axon.shared.events;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** GoF: Observer — published when a debit card is cancelled because the saga rolls back. */
@Getter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class DebitCardCancelledEvent {
    private String accountId;
    private String debitCardId;
}
