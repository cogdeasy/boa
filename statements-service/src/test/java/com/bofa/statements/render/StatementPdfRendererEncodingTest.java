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

public class StatementPdfRendererEncodingTest {

    private final StatementPdfRenderer renderer = new StatementPdfRenderer();

    @Test
    public void memoWithLineBreakRendersOnOneLine() throws Exception {
        String text = render("Main Checking", "ONLINE TRANSFER RENT\nDECEMBER TO ****3455");
        assertTrue(text, text.contains("ONLINE TRANSFER RENT DECEMBER TO"));
    }

    @Test
    public void memoWithCarriageReturnAndTabRenders() throws Exception {
        String text = render("Main Checking", "ONLINE TRANSFER A\r\nB\tC");
        assertTrue(text, text.contains("ONLINE TRANSFER A B C"));
    }

    @Test
    public void memoWithCurlyQuotesRenders() throws Exception {
        String text = render("Main Checking", "ONLINE TRANSFER MUM\u2019S \u201CGIFT\u201D");
        assertTrue(text, text.contains("ONLINE TRANSFER MUM"));
        assertTrue(text, text.contains("GIFT"));
    }

    @Test
    public void memoWithEmojiRendersPlaceholder() throws Exception {
        String text = render("Main Checking", "ONLINE TRANSFER PIZZA \uD83C\uDF55 NIGHT");
        assertTrue(text, text.contains("ONLINE TRANSFER PIZZA ? NIGHT"));
    }

    @Test
    public void nicknameOutsideFontEncodingRenders() throws Exception {
        String text = render("Holiday \uD83C\uDF84 fund\n2026", "ATM WITHDRAWAL");
        assertTrue(text, text.contains("Statement for Holiday ? fund 2026 ****3455"));
    }

    @Test
    public void plainAsciiAndLatin1LinesAreUnchanged() throws Exception {
        String text = render("Main Checking", "CAF\u00C9 NERO #12 - LONDON");
        assertTrue(text, text.contains("2026-12-05   CAF\u00C9 NERO #12 - LONDON"));
        assertTrue(text, text.contains("-25.00"));
    }

    @Test
    public void amountColumnStaysAlignedAfterSubstitution() throws Exception {
        String emoji = line(render("Main Checking", "ONLINE TRANSFER \uD83C\uDF55 TO ****3455"), "ONLINE TRANSFER");
        String plain = line(render("Main Checking", "ONLINE TRANSFER X TO ****3455"), "ONLINE TRANSFER");
        assertEquals(plain.length(), emoji.length());
    }

    private static String line(String text, String marker) {
        for (String candidate : text.split("\\r?\\n")) {
            if (candidate.contains(marker)) {
                return candidate;
            }
        }
        throw new AssertionError("no line containing " + marker + " in " + text);
    }

    private String render(String nickname, String description) throws Exception {
        Map<String, Object> posting = new LinkedHashMap<String, Object>();
        posting.put("businessDate", "2026-12-05");
        posting.put("description", description);
        posting.put("amount", "-25.00");
        List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>();
        lines.add(posting);

        Map<String, Object> statement = new LinkedHashMap<String, Object>();
        statement.put("accountNumber", "104000123455");
        statement.put("maskedNumber", "****3455");
        statement.put("nickname", nickname);
        statement.put("period", "2026-12");
        statement.put("openingBalance", "1025.00");
        statement.put("closingBalance", "1000.00");
        statement.put("lines", lines);

        PDDocument doc = PDDocument.load(renderer.render(statement));
        try {
            return new PDFTextStripper().getText(doc);
        } finally {
            doc.close();
        }
    }
}
