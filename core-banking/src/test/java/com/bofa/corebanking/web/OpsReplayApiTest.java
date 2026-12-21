package com.bofa.corebanking.web;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.embedded.LocalServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "bofa.seed.transactions-per-account=200")
public class OpsReplayApiTest {

    private static final String REPLAY = "/api/v1/ops/postings/replay";
    private static final MediaType JAVA_SERIALIZED = MediaType.parseMediaType("application/x-java-serialized-object");

    /** Stands in for a gadget class: counts every time the server deserializes an instance. */
    public static class Probe implements Serializable {
        private static final long serialVersionUID = 1L;
        static final AtomicInteger DESERIALIZED = new AtomicInteger();

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            DESERIALIZED.incrementAndGet();
        }
    }

    @Autowired
    private TestRestTemplate rest;

    @LocalServerPort
    private int port;

    @Before
    public void resetProbe() {
        Probe.DESERIALIZED.set(0);
    }

    @Test
    public void serializedObjectIsRejectedBeforeConstruction() throws Exception {
        ResponseEntity<Map> response = post("ops.batch", "Ops#Batch1", JAVA_SERIALIZED, serialize(new Probe()));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, response.getStatusCode());
        assertEquals("UNSUPPORTED_MEDIA_TYPE", response.getBody().get("code"));
        assertFalse(response.getBody().containsKey("detail"));
        assertEquals(0, Probe.DESERIALIZED.get());
    }

    @Test
    public void serializedListOfForeignClassIsRejectedBeforeConstruction() throws Exception {
        ArrayList<Object> batch = new ArrayList<Object>();
        batch.add(new Probe());
        ResponseEntity<Map> response = post("ops.batch", "Ops#Batch1", JAVA_SERIALIZED, serialize(batch));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, response.getStatusCode());
        assertEquals(0, Probe.DESERIALIZED.get());
    }

    @Test
    public void serializedBytesSentAsJsonAreRejectedBeforeConstruction() throws Exception {
        ResponseEntity<Map> response = post("ops.batch", "Ops#Batch1", MediaType.APPLICATION_JSON, serialize(new Probe()));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("BAD_REQUEST", response.getBody().get("code"));
        assertFalse(response.getBody().containsKey("detail"));
        assertEquals(0, Probe.DESERIALIZED.get());
    }

    @Test
    public void jsonBatchIsReplayed() {
        String json = "[{\"account\":\"104000123455\",\"amount\":\"10.00\"},{\"account\":\"104000123463\",\"amount\":\"2.50\"}]";
        ResponseEntity<Map> response = post("ops.batch", "Ops#Batch1", MediaType.APPLICATION_JSON, json.getBytes());
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(2, response.getBody().get("replayed"));
    }

    @Test
    public void jsonThatIsNotAnArrayOfObjectsIsRejected() {
        ResponseEntity<Map> response = post("ops.batch", "Ops#Batch1", MediaType.APPLICATION_JSON, "{\"a\":1}".getBytes());
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    public void customerCannotReplay() {
        ResponseEntity<Map> response = post("dana.whitfield", "Welcome1!", MediaType.APPLICATION_JSON, "[]".getBytes());
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    }

    @Test
    public void anonymousCallerCannotReplay() throws Exception {
        // TestRestTemplate's JDK client cannot read a 401 returned to a POST, so call the port directly.
        HttpURLConnection connection = (HttpURLConnection) new URL("http://localhost:" + port + REPLAY).openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        connection.getOutputStream().write("[]".getBytes());
        assertEquals(401, connection.getResponseCode());
    }

    private ResponseEntity<Map> post(String user, String password, MediaType contentType, byte[] body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(contentType);
        return rest.withBasicAuth(user, password).postForEntity(REPLAY, new HttpEntity<byte[]>(body, headers), Map.class);
    }

    private static byte[] serialize(Object o) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ObjectOutputStream out = new ObjectOutputStream(bytes);
        out.writeObject(o);
        out.close();
        return bytes.toByteArray();
    }
}
