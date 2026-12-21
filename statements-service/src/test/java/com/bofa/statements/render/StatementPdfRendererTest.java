package com.bofa.statements.render;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StatementPdfRendererTest {

    private final StatementPdfRenderer renderer = new StatementPdfRenderer();

    @Test
    public void printsEveryPostingOfALongStatementAcrossPages() throws Exception {
        PDDocument doc = PDDocument.load(renderer.render(statement(133)));
        try {
            String text = new PDFTextStripper().getText(doc);
            assertEquals("postings printed", 133, countPostings(text));
            assertTrue("first posting printed", text.contains("POSTING-0001"));
            assertTrue("last posting printed", text.contains("POSTING-0133"));
            assertEquals("pages", 3, doc.getNumberOfPages());
            assertTrue("last page is numbered", text.contains("Page 3 of 3"));
        } finally {
            doc.close();
        }
    }

    @Test
    public void shortStatementStaysOnOnePage() throws Exception {
        PDDocument doc = PDDocument.load(renderer.render(statement(40)));
        try {
            assertEquals("postings printed", 40, countPostings(new PDFTextStripper().getText(doc)));
            assertEquals("pages", 1, doc.getNumberOfPages());
        } finally {
            doc.close();
        }
    }

    @Test
    public void emptyStatementRendersHeaderOnly() throws Exception {
        PDDocument doc = PDDocument.load(renderer.render(statement(0)));
        try {
            assertEquals("pages", 1, doc.getNumberOfPages());
            assertTrue(new PDFTextStripper().getText(doc).contains("Period 2026-11"));
        } finally {
            doc.close();
        }
    }

    private static int countPostings(String text) {
        int count = 0;
        int at = 0;
        while ((at = text.indexOf("POSTING-", at)) >= 0) {
            count++;
            at++;
        }
        return count;
    }

    private static Map<String, Object> statement(int postings) {
        List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>();
        for (int i = 1; i <= postings; i++) {
            Map<String, Object> line = new LinkedHashMap<String, Object>();
            line.put("businessDate", "2026-11-" + String.format("%02d", 1 + (i % 30)));
            line.put("description", String.format("POSTING-%04d", i));
            line.put("amount", "-12.34");
            lines.add(line);
        }
        Map<String, Object> statement = new LinkedHashMap<String, Object>();
        statement.put("accountNumber", "104000123455");
        statement.put("maskedNumber", "********3455");
        statement.put("nickname", "Advantage Checking");
        statement.put("period", "2026-11");
        statement.put("openingBalance", "1000.00");
        statement.put("closingBalance", "900.00");
        statement.put("lines", lines);
        return statement;
    }
}
