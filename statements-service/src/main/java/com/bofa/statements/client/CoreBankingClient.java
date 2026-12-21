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
import java.util.List;
import java.util.Map;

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

    /** Every posting in the period: reads pages until core-banking's {@code total} is reached. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getTransactions(String accountNumber, Date from, Date to) {
        List<Map<String, Object>> postings = new ArrayList<Map<String, Object>>();
        for (int page = 0; ; page++) {
            String url = UriComponentsBuilder.fromHttpUrl(baseUrl + "/accounts/" + accountNumber + "/transactions")
                    .queryParam("from", BankDates.formatDate(from))
                    .queryParam("to", BankDates.formatDate(to))
                    .queryParam("page", page)
                    .queryParam("size", PAGE_SIZE)
                    .build().toUriString();
            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<Void>(headers), Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null || body.get("content") == null) {
                throw new IllegalStateException("No postings page " + page + " returned for statement period");
            }
            List<Map<String, Object>> content = (List<Map<String, Object>>) body.get("content");
            long total = ((Number) body.get("total")).longValue();
            if (content.size() > PAGE_SIZE || (content.size() < PAGE_SIZE && postings.size() + content.size() < total)) {
                throw new IllegalStateException("core-banking returned " + content.size() + " postings for a page of "
                        + PAGE_SIZE + "; statement would be incomplete");
            }
            postings.addAll(content);
            if (postings.size() >= total || content.isEmpty()) {
                return postings;
            }
        }
    }
}
