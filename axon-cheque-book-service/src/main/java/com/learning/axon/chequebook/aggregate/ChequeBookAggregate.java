package com.learning.axon.chequebook.aggregate;

import com.learning.axon.chequebook.exception.CancelIssuedChequeBookException;
import com.learning.axon.shared.commands.CancelIssuedChequeBookCommand;
import com.learning.axon.shared.commands.IssueChequeBookCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.ChequeBookCancelledEvent;
import com.learning.axon.shared.events.ChequeBookIssuedEvent;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.eventsourcing.EventSourcingHandler;
import org.axonframework.modelling.command.AggregateCreationPolicy;
import org.axonframework.modelling.command.AggregateIdentifier;
import org.axonframework.modelling.command.AggregateLifecycle;
import org.axonframework.modelling.command.CreationPolicy;
import org.axonframework.spring.stereotype.Aggregate;

/**
 * GoF: Command — handles IssueChequeBookCommand and CancelIssuedChequeBookCommand.
 * GoF: Observer — updates state via @EventSourcingHandler.
 *
 * <p>Toggle {@code failure = true} to simulate a saga rollback scenario.
 */
@Getter
@Slf4j
@Aggregate
@NoArgsConstructor
public class ChequeBookAggregate {

    @AggregateIdentifier
    private String chequeBookId;

    private String accountId;
    private String debitCardId;
    private Status status;

    /** Set to {@code true} to test saga compensating transactions. */
    private boolean failure = false;

    @CommandHandler
    public ChequeBookAggregate(IssueChequeBookCommand cmd) {
        if (failure) {
            throw new CancelIssuedChequeBookException(
                    "Simulated cheque book failure — triggering saga rollback");
        }
        log.info("Issuing cheque book [{}] for account [{}]", cmd.getChequeBookId(), cmd.getAccountId());
        AggregateLifecycle.apply(
                new ChequeBookIssuedEvent(cmd.getAccountId(), cmd.getDebitCardId(), cmd.getChequeBookId()));
    }

    /**
     * Compensating action. The saga also cancels when issuing failed, so the cheque book may not
     * exist: CREATE_IF_MISSING records the cancellation anyway.
     */
    @CommandHandler
    @CreationPolicy(AggregateCreationPolicy.CREATE_IF_MISSING)
    public void on(CancelIssuedChequeBookCommand cmd) {
        if (status == Status.CHEQUE_BOOK_CANCELLED) {
            return;
        }
        log.info("Cancelling cheque book [{}] of account [{}]", cmd.getChequeBookId(), cmd.getAccountId());
        AggregateLifecycle.apply(new ChequeBookCancelledEvent(
                cmd.getAccountId(), cmd.getDebitCardId(), cmd.getChequeBookId()));
    }

    @EventSourcingHandler
    protected void on(ChequeBookIssuedEvent event) {
        this.accountId = event.getAccountId();
        this.debitCardId = event.getDebitCardId();
        this.chequeBookId = event.getChequeBookId();
        this.status = Status.CHEQUE_BOOK_ISSUED;
    }

    @EventSourcingHandler
    protected void on(ChequeBookCancelledEvent event) {
        this.accountId = event.getAccountId();
        this.debitCardId = event.getDebitCardId();
        this.chequeBookId = event.getChequeBookId();
        this.status = Status.CHEQUE_BOOK_CANCELLED;
    }
}
