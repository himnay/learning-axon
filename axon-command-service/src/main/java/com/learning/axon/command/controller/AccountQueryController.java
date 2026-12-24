package com.learning.axon.command.controller;

import com.learning.axon.command.service.AccountQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Reads raw events from the Axon event store — useful for debugging and admin purposes. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/bank-accounts")
public class AccountQueryController {

    private final AccountQueryService accountQueryService;

    /** Every stored event of the account, oldest first. */
    @GetMapping("/{accountId}/events")
    public List<Object> listEvents(@PathVariable String accountId) {
        return accountQueryService.listEventsForAccount(accountId);
    }
}
