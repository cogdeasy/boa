package com.bofa.corebanking.security;

import org.junit.Test;

import java.io.Serializable;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

/** CVE-2015-7501 / CVE-2015-6420: the commons-collections transformer gadgets must not be deserializable. */
public class DeserializationGadgetClasspathTest {

    private static final String[] GADGETS = {
            "InvokerTransformer", "InstantiateTransformer", "InstantiateFactory", "CloneTransformer",
            "ForClosure", "WhileClosure", "PrototypeFactory$PrototypeCloneFactory",
            "PrototypeFactory$PrototypeSerializationFactory"
    };

    @Test
    public void commonsCollections3IsNotOnTheClasspath() {
        for (String gadget : GADGETS) {
            String name = "org.apache.commons.collections.functors." + gadget;
            try {
                Class.forName(name);
                fail(name + " is on the classpath; commons-collections 3.x must not be a dependency");
            } catch (ClassNotFoundException expected) {
                // not present
            }
        }
    }

    @Test
    public void commonsCollections4GadgetsAreNotSerializable() throws Exception {
        for (String gadget : GADGETS) {
            Class<?> type = Class.forName("org.apache.commons.collections4.functors." + gadget);
            assertFalse(type.getName() + " must not be Serializable (fixed in commons-collections4 4.1)",
                    Serializable.class.isAssignableFrom(type));
        }
    }
}
