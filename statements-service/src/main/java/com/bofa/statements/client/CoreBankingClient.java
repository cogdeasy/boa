package com.bofa.statements.client;

import com.bofa.common.util.BankDates;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads account and posting data from core-banking over the internal service account. */
@Component
public class CoreBankingClient {

    static final int PAGE_SIZE = 500;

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
        headers = new HttpHeaders();
        String basic = org.apache.commons.codec.binary.Base64.encodeBase64String(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
        headers.set(HttpHeaders.AUTHORIZATION, "Basic " + basic);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getAccount(String accountNumber) {
        ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/accounts/" + accountNumber,
                HttpMethod.GET, new HttpEntity<Void>(headers), Map.class);
        return response.getBody();
    }

    /**
     * Every posting in the period, with the ledger balance that belongs to exactly that posting set.
     * The first page fixes the set ({@code asOfId}); later pages are read against it, so a posting made
     * while the statement is being built is neither missed nor shown twice.
     */
    public PostingSnapshot getTransactions(String accountNumber, Date from, Date to) {
        return getTransactions(accountNumber, from, to, null);
    }

    /**
     * As above, read against an already fixed posting set when {@code asOfId} is given. A null {@code to}
     * reads up to the current business date.
     */
    @SuppressWarnings("unchecked")
    public PostingSnapshot getTransactions(String accountNumber, Date from, Date to, Long asOfId) {
        List<Map<String, Object>> postings = new ArrayList<Map<String, Object>>();
        Set<Object> ids = new HashSet<Object>();
        String ledgerBalance = null;
        for (int page = 0; ; page++) {
            UriComponentsBuilder url = UriComponentsBuilder.fromHttpUrl(baseUrl + "/accounts/" + accountNumber + "/transactions")
                    .queryParam("from", BankDates.formatDate(from));
            if (to != null) {
                url.queryParam("to", BankDates.formatDate(to));
            }
            url.queryParam("page", page).queryParam("size", PAGE_SIZE);
            if (asOfId != null) {
                url.queryParam("asOfId", asOfId);
            }
            ResponseEntity<Map> response = restTemplate.exchange(url.build().toUriString(), HttpMethod.GET,
                    new HttpEntity<Void>(headers), Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null || body.get("content") == null || body.get("asOfId") == null || body.get("ledgerBalanceAsOf") == null) {
                throw new IllegalStateException("No postings page " + page + " returned for statement period");
            }
            long pageAsOfId = ((Number) body.get("asOfId")).longValue();
            if (asOfId == null) {
                asOfId = pageAsOfId;
            } else if (asOfId != pageAsOfId) {
                throw new IllegalStateException("core-banking changed the posting set between pages; statement would be inconsistent");
            }
            if (ledgerBalance == null) {
                ledgerBalance = String.valueOf(body.get("ledgerBalanceAsOf"));
            }
            List<Map<String, Object>> content = (List<Map<String, Object>>) body.get("content");
            long total = ((Number) body.get("total")).longValue();
            if (content.size() > PAGE_SIZE || (content.size() < PAGE_SIZE && postings.size() + content.size() < total)) {
                throw new IllegalStateException("core-banking returned " + content.size() + " postings for a page of "
                        + PAGE_SIZE + "; statement would be incomplete");
            }
            for (Map<String, Object> posting : content) {
                if (!ids.add(posting.get("id"))) {
                    throw new IllegalStateException("core-banking returned a posting twice; statement would be wrong");
                }
            }
            postings.addAll(content);
            if (postings.size() >= total || content.isEmpty()) {
                return new PostingSnapshot(postings, ledgerBalance, asOfId);
            }
        }
    }

    /** The postings of a period and the ledger balance as it stood for that same set of postings. */
    public static final class PostingSnapshot {
        private final List<Map<String, Object>> postings;
        private final String ledgerBalance;
        private final long asOfId;

        public PostingSnapshot(List<Map<String, Object>> postings, String ledgerBalance, long asOfId) {
            this.postings = postings;
            this.ledgerBalance = ledgerBalance;
            this.asOfId = asOfId;
        }

        public long getAsOfId() {
            return asOfId;
        }

        public List<Map<String, Object>> getPostings() {
            return postings;
        }

        public String getLedgerBalance() {
            return ledgerBalance;
        }
    }
}
