package com.bofa.corebanking.config;

import org.junit.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** BOF-17: application.yml must not carry literal credentials; they come from the environment. */
public class ApplicationConfigSecretsTest {

    @Test
    public void credentialKeysHoldNoLiteralValue() throws Exception {
        List<String> checked = new ArrayList<String>();
        List<String> literals = new ArrayList<String>();
        try (InputStream in = getClass().getResourceAsStream("/application.yml")) {
            for (Object document : new Yaml().loadAll(in)) {
                collect("", document, checked, literals);
            }
        }
        assertFalse("no credential keys found in application.yml", checked.isEmpty());
        assertTrue("literal credentials in application.yml: " + literals, literals.isEmpty());
    }

    private static void collect(String path, Object node, List<String> checked, List<String> literals) {
        if (node instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) node).entrySet()) {
                collect(path.isEmpty() ? String.valueOf(entry.getKey()) : path + "." + entry.getKey(),
                        entry.getValue(), checked, literals);
            }
            return;
        }
        String key = path.toLowerCase();
        if (!key.contains("password") && !key.contains("secret")) {
            return;
        }
        checked.add(path);
        String value = node == null ? "" : String.valueOf(node).trim();
        if (!value.isEmpty() && !value.matches("\\$\\{[A-Z0-9_]+(:)?}")) {
            literals.add(path);
        }
    }
}
