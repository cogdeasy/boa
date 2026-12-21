package com.bofa.corebanking;

import org.apache.commons.io.FilenameUtils;
import org.junit.Test;

import static org.junit.Assert.assertNull;

/** CVE-2021-29425: commons-io before 2.7 let "//../foo" and "\\..\foo" through normalize() unchanged. */
public class CommonsIoPathTraversalTest {

    @Test
    public void normalizeRejectsTraversalAboveDoubleSlashRoot() {
        assertNull(FilenameUtils.normalize("//../foo"));
        assertNull(FilenameUtils.normalize("\\\\..\\foo"));
    }
}
