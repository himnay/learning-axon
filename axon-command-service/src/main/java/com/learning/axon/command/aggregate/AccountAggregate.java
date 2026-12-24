package com.learning.axon.command.aggregate;

import com.learning.axon.shared.commands.CreateAccountCommand;
import com.learning.axon.shared.commands.CreditMoneyCommand;
import com.learning.axon.shared.commands.DebitMoneyCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.eventsourcing.EventSourcingHandler;
import org.axonframework.modelling.command.AggregateIdentifier;
import org.axonframework.modelling.command.AggregateLifecycle;
import org.axonframework.spring.stereotype.Aggregate;

/**
 * GoF: Command — receives commands and applies domain events.
 * GoF: Observer — via EventSourcingHandler methods that react to stored events.
 * GoF: Factory — Axon's auto-configured event-sourcing repository re-creates instances from events/snapshots.
 *
 * <p>Snapshot threshold configured in {@code AxonSnapshotConfig} controls when a snapshot is taken.
 */
@Getter
@NoArgsConstructor
@Aggregate(snapshotTriggerDefinition = "accountSnapshotTrigger", cache = "eventCache")
public class AccountAggregate {

    @AggregateIdentifier
    private String id;

    private double accountBalance;
    private String currency;
    private Status status;

    // ── Command handlers: decide, then apply events ───────────────────────────

    @CommandHandler
    public AccountAggregate(CreateAccountCommand cmd) {
        AggregateLifecycle.apply(
                new AccountCreatedEvent(cmd.getId(), cmd.getAccountBalance(), cmd.getCurrency(), Status.CREATED));
        if (cmd.getAccountBalance() > 100) {
            AggregateLifecycle.apply(new AccountActivatedEvent(
                    cmd.getId(), cmd.getAccountBalance(), cmd.getCurrency(), Status.ACTIVATED));
        }
    }

    @CommandHandler
    protected void on(CreditMoneyCommand cmd) {
        requireAccountCurrency(cmd.getCurrency());
        boolean wasOverdrawn = accountBalance < 0;
        AggregateLifecycle.apply(
                new MoneyCreditedEvent(cmd.getId(), cmd.getCreditAmount(), cmd.getCurrency()));
        // apply() has already run the event sourcing handler below: accountBalance is the new balance.
        if (wasOverdrawn && accountBalance >= 0) {
            AggregateLifecycle.apply(new AccountActivatedEvent(cmd.getId(), Status.ACTIVATED));
        }
    }

    @CommandHandler
    protected void on(DebitMoneyCommand cmd) {
        requireAccountCurrency(cmd.getCurrency());
        boolean wasOverdrawn = accountBalance < 0;
        AggregateLifecycle.apply(
                new MoneyDebitedEvent(cmd.getId(), cmd.getDebitAmount(), cmd.getCurrency()));
        if (!wasOverdrawn && accountBalance < 0) {
            AggregateLifecycle.apply(new AccountHeldEvent(cmd.getId(), Status.HOLD));
        }
    }

    private void requireAccountCurrency(String commandCurrency) {
        if (!currency.equals(commandCurrency)) {
            throw new IllegalArgumentException(
                    "Account [" + id + "] is in " + currency + ", not in " + commandCurrency);
        }
    }

    // ── Event sourcing handlers: only copy the event into the state ───────────

    @EventSourcingHandler
    protected void on(AccountCreatedEvent event) {
        this.id = event.getId();
        this.accountBalance = event.getAccountBalance();
        this.currency = event.getCurrency();
        this.status = event.getStatus();
    }

    @EventSourcingHandler
    protected void on(AccountActivatedEvent event) {
        this.status = event.getStatus();
    }

    @EventSourcingHandler
    protected void on(MoneyCreditedEvent event) {
        this.accountBalance += event.getCreditAmount();
    }

    @EventSourcingHandler
    protected void on(MoneyDebitedEvent event) {
        this.accountBalance -= event.getDebitAmount();
    }

    @EventSourcingHandler
    protected void on(AccountHeldEvent event) {
        this.status = event.getStatus();
    }
}
