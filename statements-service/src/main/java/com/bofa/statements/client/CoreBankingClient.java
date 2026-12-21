package com.bofa.statements.client;

import com.bofa.common.util.AccountNumbers;
import com.bofa.common.util.BankDates;
import com.bofa.statements.security.StatementCaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriTemplateHandler;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Reads account and posting data from core-banking over the internal service account. */
@Component
public class CoreBankingClient {

    private static final Logger log = LoggerFactory.getLogger(CoreBankingClient.class);

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${bofa.core-banking.base-url:http://localhost:8080/api/v1}")
    private String baseUrl;

    @Value("${bofa.core-banking.username:svc.payments}")
    private String username;

    @Value("${bofa.core-banking.password:}")
    private String password;

    private HttpHeaders headers;

    @PostConstruct
    void init() {
        headers = basicAuth(username, password);
        // Encode every reserved character in a URI variable, so a value can never add a path segment or query.
        DefaultUriTemplateHandler uriTemplates = new DefaultUriTemplateHandler();
        uriTemplates.setStrictEncoding(true);
        restTemplate.setUriTemplateHandler(uriTemplates);
    }

    private static HttpHeaders basicAuth(String user, String pass) {
        HttpHeaders h = new HttpHeaders();
        String basic = org.apache.commons.codec.binary.Base64.encodeBase64String(
                (user + ":" + pass).getBytes(StandardCharsets.UTF_8));
        h.set(HttpHeaders.AUTHORIZATION, "Basic " + basic);
        return h;
    }

    /**
     * Checks a caller's own credentials against core-banking {@code GET /customers/me}, which only a CUSTOMER
     * may call: 200 is a customer, 403 is a signed-in staff user (TELLER, OPS).
     *
     * @return the caller, or null when core-banking does not accept the credentials
     */
    @SuppressWarnings("unchecked")
    public StatementCaller resolveCaller(String callerUsername, String callerPassword) {
        try {
            ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/customers/me", HttpMethod.GET,
                    new HttpEntity<Void>(basicAuth(callerUsername, callerPassword)), Map.class);
            Map<String, Object> body = response.getBody();
            Object cif = body == null ? null : body.get("cif");
            if (response.getStatusCode() != HttpStatus.OK || cif == null || String.valueOf(cif).isEmpty()) {
                return null;
            }
            return StatementCaller.customer(callerUsername, String.valueOf(cif));
        } catch (HttpClientErrorException e) {
            return e.getStatusCode() == HttpStatus.FORBIDDEN ? StatementCaller.staff(callerUsername) : null;
        }
    }

    /** True when the account is one of the accounts core-banking lists under the CIF. */
    @SuppressWarnings("unchecked")
    public boolean isAccountOfCustomer(String cif, String accountNumber) {
        ResponseEntity<List> response = restTemplate.exchange(baseUrl + "/customers/{cif}/accounts",
                HttpMethod.GET, new HttpEntity<Void>(headers), List.class, cif);
        List<Map<String, Object>> accounts = response.getBody();
        if (accounts == null) {
            return false;
        }
        for (Map<String, Object> account : accounts) {
            if (accountNumber.equals(account.get("accountNumber"))) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getAccount(String accountNumber) {
        ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/accounts/{accountNumber}",
                HttpMethod.GET, new HttpEntity<Void>(headers), Map.class, accountNumber);
        return response.getBody();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getTransactions(String accountNumber, Date from, Date to) {
        ResponseEntity<Map> response = restTemplate.exchange(
                baseUrl + "/accounts/{accountNumber}/transactions?from={from}&to={to}&size={size}",
                HttpMethod.GET, new HttpEntity<Void>(headers), Map.class,
                accountNumber, BankDates.formatDate(from), BankDates.formatDate(to), 500);
        Map<String, Object> body = response.getBody();
        if (body == null || body.get("content") == null) {
            log.warn("No postings returned for {}", AccountNumbers.mask(accountNumber));
            return Collections.emptyList();
        }
        return (List<Map<String, Object>>) body.get("content");
    }
}
