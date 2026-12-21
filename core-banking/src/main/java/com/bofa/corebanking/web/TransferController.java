package com.bofa.corebanking.web;

import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.domain.Transfer;
import com.bofa.corebanking.service.AccountService;
import com.bofa.corebanking.service.TransferService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private static final String SUSPENSE_PRODUCT = "GL-SUSP";

    private final TransferService transferService;
    private final AccountService accountService;
    private final CurrentUser currentUser;
    private final String paymentsHubUser;

    @Autowired
    public TransferController(TransferService transferService, AccountService accountService, CurrentUser currentUser,
                              @Value("${bofa.payments-hub.service-user:}") String paymentsHubUser) {
        this.transferService = transferService;
        this.accountService = accountService;
        this.currentUser = currentUser;
        this.paymentsHubUser = paymentsHubUser;
    }

    @RequestMapping(method = RequestMethod.POST)
    @ResponseStatus(HttpStatus.CREATED)
    public Transfer create(@RequestBody TransferRequest request) {
        assertMayDebit(accountService.getAccount(request.fromAccount), request.toAccount);
        return transferService.transfer(request.fromAccount, request.toAccount, new BigDecimal(request.amount),
                request.memo, request.idempotencyKey, currentUser.username(), true);
    }

    /**
     * Default-deny: a caller may debit an account only under one of the rules below. General-ledger
     * accounts are never a valid source here; no settlement role exists.
     */
    private void assertMayDebit(Account from, String toAccount) {
        boolean customerAccount = !from.isGeneralLedger() && from.getCif() != null;
        if (customerAccount) {
            if (currentUser.isCustomer()) {
                if (from.getCif().equals(currentUser.cif())) {
                    return;
                }
            } else if (currentUser.hasRole("TELLER")) {
                return;
            } else if (isPaymentsHub() && isSuspenseLedger(toAccount)) {
                return;
            }
        }
        throw new BankingException("FORBIDDEN", 403, "Not permitted to transfer from this account");
    }

    private boolean isPaymentsHub() {
        return currentUser.hasRole("OPS") && !paymentsHubUser.isEmpty()
                && paymentsHubUser.equals(currentUser.username());
    }

    private boolean isSuspenseLedger(String accountNumber) {
        return accountNumber != null && SUSPENSE_PRODUCT.equals(accountService.getAccount(accountNumber).getProductCode());
    }

    @RequestMapping(value = "/{transferId}", method = RequestMethod.GET)
    public Transfer get(@PathVariable String transferId) {
        return transferService.get(transferId);
    }

    public static class TransferRequest {
        public String fromAccount;
        public String toAccount;
        public String amount;
        public String memo;
        public String idempotencyKey;
    }
}
