package com.bofa.corebanking.service;

import com.bofa.corebanking.dao.AccountDao;
import com.bofa.corebanking.dao.ProductLimitDao;
import com.bofa.corebanking.dao.TransactionDao;
import com.bofa.corebanking.dao.TransferDao;
import com.bofa.corebanking.domain.Account;
import com.bofa.corebanking.domain.BankingException;
import com.bofa.corebanking.domain.Transaction;
import com.bofa.corebanking.domain.Transfer;
import org.junit.Test;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.Matchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyZeroInteractions;
import static org.mockito.Mockito.when;

public class TransferServiceTest {

    @Test
    public void destinationProductWithoutLimitFailsClosed() {
        AccountDao accounts = mock(AccountDao.class);
        TransferDao transfers = mock(TransferDao.class);
        ProductLimitDao limits = mock(ProductLimitDao.class);
        when(accounts.findByNumber("104000123455")).thenReturn(account("104000123455", "DDA-CHK"));
        when(accounts.findByNumber("440000999990")).thenReturn(account("440000999990", "CC-AMEX"));
        when(limits.findPerTransferLimit("CC-AMEX")).thenReturn(null);

        TransferService service = new TransferService(accounts, mock(TransactionDao.class), transfers, limits);
        try {
            service.transfer("104000123455", "440000999990", new BigDecimal("10.00"), null, null, "dana.whitfield", true);
            fail("expected BankingException");
        } catch (BankingException e) {
            assertEquals("PRODUCT_LIMIT_NOT_CONFIGURED", e.getCode());
            assertEquals(422, e.getHttpStatus());
        }
        verifyZeroInteractions(transfers);
    }

    @Test
    public void idempotencyKeyRejectedByTheDatabaseIsReportedAsDuplicate() {
        AccountDao accounts = mock(AccountDao.class);
        TransferDao transfers = mock(TransferDao.class);
        ProductLimitDao limits = mock(ProductLimitDao.class);
        TransactionDao transactions = mock(TransactionDao.class);
        when(accounts.findByNumber("104000123455")).thenReturn(account("104000123455", "DDA-CHK"));
        when(accounts.findByNumber("104000123463")).thenReturn(account("104000123463", "DDA-SAV"));
        when(limits.findPerTransferLimit("DDA-SAV")).thenReturn(new BigDecimal("25000.00"));
        when(transfers.findByIdempotencyKey("key-1")).thenReturn(null);
        doThrow(new DuplicateKeyException("unique index violated")).when(transfers).insert(any(Transfer.class));

        TransferService service = new TransferService(accounts, transactions, transfers, limits);
        try {
            service.transfer("104000123455", "104000123463", new BigDecimal("10.00"), null, "key-1", "dana.whitfield", false);
            fail("expected BankingException");
        } catch (BankingException e) {
            assertEquals("DUPLICATE", e.getCode());
            assertEquals(409, e.getHttpStatus());
            assertEquals("Transfer already submitted", e.getMessage());
        }
        verify(transactions, never()).insert(any(Transaction.class));
    }

    private static Account account(String number, String product) {
        Account a = new Account();
        a.setAccountNumber(number);
        a.setProductCode(product);
        a.setStatus("OPEN");
        a.setLedgerBalance(new BigDecimal("5000.00"));
        a.setHoldAmount(BigDecimal.ZERO);
        return a;
    }
}
