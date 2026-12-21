package com.bofa.statements.render;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Renders the customer-facing PDF statement (the same layout the print vendor uses). */
@Component
public class StatementPdfRenderer {

    private static final float LEFT = 50;
    private static final float TOP = 760;
    private static final float FOOTER = 40;
    private static final float LEADING = 12;
    private static final int FIRST_PAGE_LINES = 55;
    private static final int NEXT_PAGE_LINES = 57;

    @SuppressWarnings("unchecked")
    public byte[] render(Map<String, Object> statement) {
        PDDocument doc = new PDDocument();
        try {
            List<Map<String, Object>> lines = (List<Map<String, Object>>) statement.get("lines");
            if (lines == null) {
                lines = Collections.emptyList();
            }
            String title = "Statement for " + statement.get("nickname") + " " + statement.get("maskedNumber");
            int pages = pageCount(lines.size());
            int next = 0;
            for (int pageNo = 1; pageNo <= pages; pageNo++) {
                PDPage page = new PDPage();
                doc.addPage(page);
                PDPageContentStream out = new PDPageContentStream(doc, page);
                try {
                    out.beginText();
                    out.newLineAtOffset(LEFT, TOP);
                    int capacity;
                    if (pageNo == 1) {
                        out.setFont(PDType1Font.HELVETICA_BOLD, 16);
                        out.showText("Bank of America");
                        out.setFont(PDType1Font.HELVETICA, 11);
                        out.newLineAtOffset(0, -24);
                        out.showText(title);
                        out.newLineAtOffset(0, -16);
                        out.showText("Period " + statement.get("period")
                                + "   Opening " + statement.get("openingBalance")
                                + "   Closing " + statement.get("closingBalance"));
                        capacity = FIRST_PAGE_LINES;
                    } else {
                        out.setFont(PDType1Font.HELVETICA, 11);
                        out.showText(title + "   Period " + statement.get("period") + " (continued)");
                        out.newLineAtOffset(0, -LEADING);
                        capacity = NEXT_PAGE_LINES;
                    }
                    out.setFont(PDType1Font.COURIER, 9);
                    for (int end = Math.min(lines.size(), next + capacity); next < end; next++) {
                        Map<String, Object> line = lines.get(next);
                        out.newLineAtOffset(0, -LEADING);
                        out.showText(String.format("%-12s %-36s %12s",
                                String.valueOf(line.get("businessDate")),
                                trim(String.valueOf(line.get("description")), 36),
                                String.valueOf(line.get("amount"))));
                    }
                    out.endText();
                    out.beginText();
                    out.setFont(PDType1Font.HELVETICA, 9);
                    out.newLineAtOffset(LEFT, FOOTER);
                    out.showText("Page " + pageNo + " of " + pages);
                    out.endText();
                } finally {
                    out.close();
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            doc.save(bytes);
            return bytes.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to render statement PDF", e);
        } finally {
            try {
                doc.close();
            } catch (Exception ignored) {
                // nothing useful to do on close failure
            }
        }
    }

    private static int pageCount(int postings) {
        if (postings <= FIRST_PAGE_LINES) {
            return 1;
        }
        return 1 + (postings - FIRST_PAGE_LINES + NEXT_PAGE_LINES - 1) / NEXT_PAGE_LINES;
    }

    private static String trim(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
