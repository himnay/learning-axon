package com.learning.axon.debitcard.aggregate;

import com.learning.axon.shared.commands.CancelIssuedDebitCardCommand;
import com.learning.axon.shared.commands.IssueDebitCardCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.DebitCardCancelledEvent;
import com.learning.axon.shared.events.DebitCardIssuedEvent;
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
 * GoF: Command — handles IssueDebitCardCommand and CancelIssuedDebitCardCommand.
 * GoF: Observer — updates state via @EventSourcingHandler.
 */
@Getter
@Slf4j
@Aggregate
@NoArgsConstructor
public class DebitCardAggregate {

    @AggregateIdentifier
    private String debitCardId;

    private String accountId;
    private Status status;

    @CommandHandler
    public DebitCardAggregate(IssueDebitCardCommand cmd) {
        log.info("Issuing debit card [{}] for account [{}]", cmd.getDebitCardId(), cmd.getAccountId());
        AggregateLifecycle.apply(new DebitCardIssuedEvent(cmd.getAccountId(), cmd.getDebitCardId()));
    }

    /**
     * Compensating action. The saga also cancels when issuing failed, so the card may not exist:
     * CREATE_IF_MISSING records the cancellation anyway, and the saga always gets its answer.
     */
    @CommandHandler
    @CreationPolicy(AggregateCreationPolicy.CREATE_IF_MISSING)
    public void on(CancelIssuedDebitCardCommand cmd) {
        if (status == Status.DEBIT_CARD_CANCELLED) {
            return;
        }
        log.info("Cancelling debit card [{}] of account [{}]", cmd.getDebitCardId(), cmd.getAccountId());
        AggregateLifecycle.apply(new DebitCardCancelledEvent(cmd.getAccountId(), cmd.getDebitCardId()));
    }

    @EventSourcingHandler
    protected void on(DebitCardIssuedEvent event) {
        this.debitCardId = event.getDebitCardId();
        this.accountId = event.getAccountId();
        this.status = Status.DEBIT_CARD_ISSUED;
    }

    @EventSourcingHandler
    protected void on(DebitCardCancelledEvent event) {
        this.debitCardId = event.getDebitCardId();
        this.accountId = event.getAccountId();
        this.status = Status.DEBIT_CARD_CANCELLED;
    }
}
