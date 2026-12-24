package com.learning.axon.shared.events;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * GoF: Observer — base class for all domain events published to Axon's event bus.
 * Concrete events extend this and carry the aggregate identifier. No setters: an event is a fact
 * and never changes.
 */
@Getter
@ToString
@EqualsAndHashCode
@NoArgsConstructor
@AllArgsConstructor
public abstract class BaseEvent<T> {
    protected T id;
}
