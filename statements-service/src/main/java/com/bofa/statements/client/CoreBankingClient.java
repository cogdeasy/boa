package com.bofa.statements.client;

import com.bofa.common.util.BankDates;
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
import org.springframework.web.util.UriComponentsBuilder;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Reads account and posting data from core-banking over the internal service account. */
@Component
public class CoreBankingClient {

    /** Marker returned by {@link #resolveCaller} for staff users, who have no CIF. */
    public static final String STAFF = "STAFF";

    private static final Logger log = LoggerFactory.getLogger(CoreBankingClient.class);

    final RestTemplate restTemplate = new RestTemplate();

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
    }

    private static HttpHeaders basicAuth(String user, String pass) {
        HttpHeaders h = new HttpHeaders();
        String basic = org.apache.commons.codec.binary.Base64.encodeBase64String(
                (user + ":" + pass).getBytes(StandardCharsets.UTF_8));
        h.set(HttpHeaders.AUTHORIZATION, "Basic " + basic);
        return h;
    }

    /**
     * Checks the caller's own credentials against core-banking.
     *
     * @return the CIF for an online-banking customer, {@link #STAFF} for a staff user,
     *         or null when core-banking rejects the credentials
     */
    @SuppressWarnings("unchecked")
    public String resolveCaller(String callerUsername, String callerPassword) {
        try {
            ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/customers/me", HttpMethod.GET,
                    new HttpEntity<Void>(basicAuth(callerUsername, callerPassword)), Map.class);
            Object cif = response.getBody() == null ? null : response.getBody().get("cif");
            return cif == null ? null : String.valueOf(cif);
        } catch (HttpClientErrorException e) {
            // 403 = signed in but not a CUSTOMER (teller, ops); anything else = not signed in
            return e.getStatusCode() == HttpStatus.FORBIDDEN ? STAFF : null;
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getAccount(String accountNumber) {
        ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/accounts/" + accountNumber,
                HttpMethod.GET, new HttpEntity<Void>(headers), Map.class);
        return response.getBody();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getTransactions(String accountNumber, Date from, Date to) {
        String url = UriComponentsBuilder.fromHttpUrl(baseUrl + "/accounts/" + accountNumber + "/transactions")
                .queryParam("from", BankDates.formatDate(from))
                .queryParam("to", BankDates.formatDate(to))
                .queryParam("size", 500)
                .build().toUriString();
        ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<Void>(headers), Map.class);
        Map<String, Object> body = response.getBody();
        if (body == null || body.get("content") == null) {
            log.warn("No postings returned for {}", accountNumber);
            return Collections.emptyList();
        }
        return (List<Map<String, Object>>) body.get("content");
    }
}
