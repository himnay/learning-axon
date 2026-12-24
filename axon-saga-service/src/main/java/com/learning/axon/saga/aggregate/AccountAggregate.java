package com.learning.axon.saga.aggregate;

import com.learning.axon.shared.commands.AccountInactiveCommand;
import com.learning.axon.shared.commands.AccountUpdateCommand;
import com.learning.axon.shared.commands.CreateAccountCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.deadline.DeadlineManager;
import org.axonframework.deadline.annotation.DeadlineHandler;
import org.axonframework.eventsourcing.EventSourcingHandler;
import org.axonframework.modelling.command.AggregateIdentifier;
import org.axonframework.modelling.command.AggregateLifecycle;
import org.axonframework.spring.stereotype.Aggregate;

import java.time.Duration;

/**
 * GoF: Command — handles CreateAccountCommand, AccountUpdateCommand, AccountInactiveCommand.
 * GoF: Observer — reacts to stored events via @EventSourcingHandler.
 * Demonstrates the Axon Deadline Manager: a message the aggregate sends to itself in the future.
 */
@Getter
@Slf4j
@Aggregate
@NoArgsConstructor
public class AccountAggregate {

    private static final String HOLD_DEADLINE = "holdAccountDeadline";

    @AggregateIdentifier
    private String accountId;

    private double accountBalance;
    private String currency;
    private Status status;

    /** Every account is activated at once; {@code AccountActivatedEvent} starts the saga. */
    @CommandHandler
    public AccountAggregate(CreateAccountCommand cmd) {
        AggregateLifecycle.apply(
                new AccountCreatedEvent(cmd.getId(), cmd.getAccountBalance(), cmd.getCurrency(), Status.CREATED));
        AggregateLifecycle.apply(
                new AccountActivatedEvent(cmd.getId(), cmd.getAccountBalance(), cmd.getCurrency(), Status.ACTIVATED));
    }

    @CommandHandler
    protected void on(AccountUpdateCommand cmd) {
        AggregateLifecycle.apply(new AccountUpdatedEvent(cmd.getAccountId(), cmd.getStatus()));
    }

    /** Only schedules: the account becomes INACTIVE when the deadline fires. */
    @CommandHandler
    public void on(AccountInactiveCommand cmd, DeadlineManager deadlineManager) {
        deadlineManager.schedule(Duration.ofSeconds(60), HOLD_DEADLINE, cmd.getAccountId());
    }

    @DeadlineHandler(deadlineName = HOLD_DEADLINE)
    public void onHoldDeadline(String accountId) {
        log.info("Deadline fired for account [{}]", accountId);
        AggregateLifecycle.apply(new AccountInactiveEvent(accountId, Status.INACTIVE));
    }

    @EventSourcingHandler
    protected void on(AccountCreatedEvent event) {
        this.accountId = event.getId();
        this.accountBalance = event.getAccountBalance();
        this.currency = event.getCurrency();
        this.status = event.getStatus();
    }

    @EventSourcingHandler
    protected void on(AccountActivatedEvent event) {
        this.status = event.getStatus();
    }

    @EventSourcingHandler
    protected void on(AccountUpdatedEvent event) {
        this.status = event.getStatus();
    }

    @EventSourcingHandler
    protected void on(AccountInactiveEvent event) {
        this.status = event.getStatus();
    }
}
