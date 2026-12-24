package com.learning.axon.shared.queries;

/** Subscription query for one account. {@code offset} and {@code limit} are carried but not used yet. */
public record AccountDetailsQuery(String id, int offset, int limit) {}
