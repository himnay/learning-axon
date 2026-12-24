package com.learning.axon.debitcard.aggregate;

import com.learning.axon.shared.commands.CancelIssuedDebitCardCommand;
import com.learning.axon.shared.commands.IssueDebitCardCommand;
import com.learning.axon.shared.events.DebitCardCancelledEvent;
import com.learning.axon.shared.events.DebitCardIssuedEvent;
import org.axonframework.eventsourcing.eventstore.EventStoreException;
import org.axonframework.test.aggregate.AggregateTestFixture;
import org.axonframework.test.aggregate.FixtureConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("DebitCardAggregate Unit Tests")
class DebitCardAggregateTest {

    private FixtureConfiguration<DebitCardAggregate> fixture;

    @BeforeEach
    void setUp() {
        fixture = new AggregateTestFixture<>(DebitCardAggregate.class);
    }

    @Test
    @DisplayName("should publish DebitCardIssuedEvent when IssueDebitCardCommand is received")
    void issueDebitCard_shouldPublishEvent() {
        fixture.givenNoPriorActivity()
                .when(IssueDebitCardCommand.builder()
                        .accountId("acc-1")
                        .debitCardId("dc-1")
                        .build())
                .expectSuccessfulHandlerExecution()
                .expectEvents(new DebitCardIssuedEvent("acc-1", "dc-1"));
    }

    @Test
    @DisplayName("should cancel an issued card")
    void cancel_shouldCancelIssuedCard() {
        fixture.given(new DebitCardIssuedEvent("acc-1", "dc-1"))
                .when(new CancelIssuedDebitCardCommand("acc-1", "dc-1"))
                .expectSuccessfulHandlerExecution()
                .expectEvents(new DebitCardCancelledEvent("acc-1", "dc-1"));
    }

    @Test
    @DisplayName("should confirm the cancellation even when the card was never issued")
    void cancel_whenNeverIssued_shouldStillConfirm() {
        fixture.givenNoPriorActivity()
                .when(new CancelIssuedDebitCardCommand("acc-1", "dc-1"))
                .expectSuccessfulHandlerExecution()
                .expectEvents(new DebitCardCancelledEvent("acc-1", "dc-1"));
    }

    @Test
    @DisplayName("should ignore a second cancellation")
    void cancel_twice_shouldDoNothing() {
        fixture.given(new DebitCardIssuedEvent("acc-1", "dc-1"), new DebitCardCancelledEvent("acc-1", "dc-1"))
                .when(new CancelIssuedDebitCardCommand("acc-1", "dc-1"))
                .expectSuccessfulHandlerExecution()
                .expectNoEvents();
    }

    @Test
    @DisplayName("should refuse an issue command that arrives after the cancellation")
    void issue_afterCancellation_shouldBeRefused() {
        fixture.given(new DebitCardCancelledEvent("acc-1", "dc-1"))
                .when(new IssueDebitCardCommand("acc-1", "dc-1"))
                .expectException(EventStoreException.class);
    }
}
