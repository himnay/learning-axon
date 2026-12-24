package com.learning.axon.query.entity;

import com.learning.axon.shared.enums.Status;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * JPA read-model entity — the query-side projection maintained by event handlers.
 */
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "account_details")
public class AccountEntity {

    @Id
    @Column(name = "account_id")
    private String id;

    @Column(name = "account_balance")
    private double accountBalance;

    @Column(name = "currency")
    private String currency;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private Status status;

    /**
     * Sequence number of the last account event applied to this row (the first event is 0). It
     * identifies events that arrive twice, and shows how far the read model has come.
     */
    @Column(name = "last_sequence_number")
    private long lastSequenceNumber;
}
