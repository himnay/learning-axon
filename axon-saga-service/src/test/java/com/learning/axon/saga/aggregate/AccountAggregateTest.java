package com.learning.axon.saga.aggregate;

import com.learning.axon.shared.commands.AccountInactiveCommand;
import com.learning.axon.shared.commands.AccountUpdateCommand;
import com.learning.axon.shared.commands.CreateAccountCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.AccountActivatedEvent;
import com.learning.axon.shared.events.AccountCreatedEvent;
import com.learning.axon.shared.events.AccountInactiveEvent;
import com.learning.axon.shared.events.AccountUpdatedEvent;
import org.axonframework.test.aggregate.AggregateTestFixture;
import org.axonframework.test.aggregate.FixtureConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Saga-side AccountAggregate Unit Tests")
class AccountAggregateTest {

    private static final AccountCreatedEvent CREATED = new AccountCreatedEvent("acc-1", 50.0, "EUR", Status.CREATED);
    private static final AccountActivatedEvent ACTIVATED =
            new AccountActivatedEvent("acc-1", 50.0, "EUR", Status.ACTIVATED);

    private FixtureConfiguration<AccountAggregate> fixture;

    @BeforeEach
    void setUp() {
        fixture = new AggregateTestFixture<>(AccountAggregate.class);
    }

    @Test
    @DisplayName("should create and activate the account whatever the opening balance")
    void create_shouldActivate() {
        fixture.givenNoPriorActivity()
                .when(new CreateAccountCommand("acc-1", 50.0, "EUR"))
                .expectEvents(CREATED, ACTIVATED);
    }

    @Test
    @DisplayName("should become COMPLETED when the saga finishes")
    void update_shouldComplete() {
        fixture.given(CREATED, ACTIVATED)
                .when(AccountUpdateCommand.builder().accountId("acc-1").status(Status.COMPLETED).build())
                .expectEvents(new AccountUpdatedEvent("acc-1", Status.COMPLETED))
                .expectState(account -> assertThat(account.getStatus()).isEqualTo(Status.COMPLETED));
    }

    @Test
    @DisplayName("should only schedule the deadline when AccountInactiveCommand arrives")
    void inactive_shouldScheduleDeadline() {
        fixture.given(CREATED, ACTIVATED)
                .when(AccountInactiveCommand.builder().accountId("acc-1").build())
                .expectNoEvents()
                .expectScheduledDeadlineWithName(Duration.ofSeconds(60), "holdAccountDeadline");
    }

    @Test
    @DisplayName("should become INACTIVE when the deadline fires")
    void deadline_shouldInactivate() {
        fixture.given(CREATED, ACTIVATED)
                .andGivenCommands(AccountInactiveCommand.builder().accountId("acc-1").build())
                .whenThenTimeElapses(Duration.ofSeconds(60))
                .expectTriggeredDeadlinesWithName("holdAccountDeadline")
                .expectEvents(new AccountInactiveEvent("acc-1", Status.INACTIVE))
                .expectState(account -> assertThat(account.getStatus()).isEqualTo(Status.INACTIVE));
    }
}
