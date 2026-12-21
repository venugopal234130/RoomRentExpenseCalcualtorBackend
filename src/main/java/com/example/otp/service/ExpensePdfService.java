package com.example.otp.service;

import com.example.otp.entity.Expense;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ExpensePdfService {
    private static final double PAGE_WIDTH = 595.28;   // A4 portrait
    private static final double PAGE_HEIGHT = 841.89;
    private static final double MARGIN = 36.0;
    private static final double TABLE_RIGHT = PAGE_WIDTH - MARGIN;
    private static final double TABLE_WIDTH = TABLE_RIGHT - MARGIN;
    private static final double ROW_HEIGHT = 20.0;
    private static final double BOTTOM_LIMIT = 56.0;

    private static final DateTimeFormatter GENERATED_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy");

    // Column X start positions (total width ~523pt)
    private static final double COL_TITLE = MARGIN + 4;          // width ~136
    private static final double COL_CATEGORY = MARGIN + 142;     // width ~72
    private static final double COL_DATE = MARGIN + 216;         // width ~62
    private static final double COL_PAID_BY = MARGIN + 280;      // width ~74
    private static final double COL_AMOUNT = MARGIN + 356;       // width ~62
    private static final double COL_SPLIT = MARGIN + 420;        // width ~30
    private static final double COL_SHARE = MARGIN + 452;        // width ~68

    public byte[] generateIndividualSharePdf(
            String recipientPhone,
            String senderPhone,
            List<Expense> expenses,
            BigDecimal totalAmount,
            BigDecimal splitShareAmount,
            String note,
            Instant generatedAt) {

        List<String> pageStreams = buildPages(
                recipientPhone, senderPhone, expenses, totalAmount, splitShareAmount, note, generatedAt
        );
        return assemblePdf(pageStreams);
    }

    private List<String> buildPages(
            String recipientPhone,
            String senderPhone,
            List<Expense> expenses,
            BigDecimal totalAmount,
            BigDecimal splitShareAmount,
            String note,
            Instant generatedAt) {

        List<String> pages = new ArrayList<>();
        StringBuilder s = new StringBuilder();
        double y = startFirstPage(s, recipientPhone, senderPhone, expenses.size(), totalAmount, splitShareAmount, note, generatedAt);
        y = drawTableHeader(s, y);

        if (expenses.isEmpty()) {
            drawText(s, "F1", 9, COL_TITLE, y - 14, "No expenses recorded.", 0.35, 0.38, 0.42);
            y -= ROW_HEIGHT;
        } else {
            for (int i = 0; i < expenses.size(); i++) {
                if (y - ROW_HEIGHT < BOTTOM_LIMIT + 32) {
                    drawFooter(s, pages.size() + 1);
                    pages.add(s.toString());
                    s = new StringBuilder();
                    y = startContinuationPage(s, recipientPhone);
                    y = drawTableHeader(s, y);
                }
                Expense e = expenses.get(i);
                int split = Math.max(1, e.getSplitAmong());
                BigDecimal share = e.getAmount().divide(BigDecimal.valueOf(split), 2, RoundingMode.HALF_UP);

                if (i % 2 == 1) {
                    fillRect(s, MARGIN, y - ROW_HEIGHT, TABLE_WIDTH, ROW_HEIGHT, 0.96, 0.97, 0.97);
                }

                double textY = y - 13.5;
                drawText(s, "F1", 8, COL_TITLE, textY, truncate(e.getTitle(), 26), 0.10, 0.13, 0.12);
                drawText(s, "F1", 7.5, COL_CATEGORY, textY, truncate(e.getCategory(), 14), 0.30, 0.35, 0.34);
                drawText(s, "F1", 7.5, COL_DATE, textY, e.getDate().format(DATE_FMT), 0.30, 0.35, 0.34);
                drawText(s, "F1", 7.5, COL_PAID_BY, textY, truncate(e.getPaidBy(), 14), 0.30, 0.35, 0.34);
                drawText(s, "F1", 8, COL_AMOUNT, textY, formatRs(e.getAmount()), 0.10, 0.13, 0.12);
                drawText(s, "F1", 8, COL_SPLIT + 6, textY, String.valueOf(split), 0.30, 0.35, 0.34);
                drawText(s, "F2", 8, COL_SHARE, textY, formatRs(share), 0.06, 0.45, 0.40);

                drawLine(s, MARGIN, y - ROW_HEIGHT, TABLE_RIGHT, y - ROW_HEIGHT, 0.88, 0.90, 0.90, 0.5);
                y -= ROW_HEIGHT;
            }
        }

        // Totals row
        if (y - 34 < BOTTOM_LIMIT) {
            drawFooter(s, pages.size() + 1);
            pages.add(s.toString());
            s = new StringBuilder();
            y = startContinuationPage(s, recipientPhone);
        }
        fillRect(s, MARGIN, y - 24, TABLE_WIDTH, 24, 0.90, 0.96, 0.95);
        drawLine(s, MARGIN, y, TABLE_RIGHT, y, 0.06, 0.45, 0.40, 1.0);
        drawText(s, "F2", 9, COL_TITLE, y - 15.5, "TOTAL (" + expenses.size() + " expenses)", 0.07, 0.16, 0.15);
        drawText(s, "F2", 9, COL_AMOUNT, y - 15.5, formatRs(totalAmount), 0.07, 0.16, 0.15);
        drawText(s, "F2", 9, COL_SHARE, y - 15.5, formatRs(splitShareAmount), 0.06, 0.45, 0.40);
        drawLine(s, MARGIN, y - 24, TABLE_RIGHT, y - 24, 0.06, 0.45, 0.40, 1.0);

        drawFooter(s, pages.size() + 1);
        pages.add(s.toString());
        return pages;
    }

    private double startFirstPage(
            StringBuilder s,
            String recipientPhone,
            String senderPhone,
            int expenseCount,
            BigDecimal totalAmount,
            BigDecimal splitShareAmount,
            String note,
            Instant generatedAt) {

        double top = PAGE_HEIGHT - MARGIN;
        // Header banner
        fillRect(s, MARGIN, top - 62, TABLE_WIDTH, 62, 0.07, 0.16, 0.15);
        drawText(s, "F2", 16, MARGIN + 16, top - 26, "RoomRentExpense Calculator", 1.0, 1.0, 1.0);
        drawText(s, "F1", 10, MARGIN + 16, top - 44, "Individual Split Share Statement", 0.78, 0.90, 0.88);
        drawText(s, "F1", 8, TABLE_RIGHT - 150, top - 24, "Generated: " + GENERATED_FMT.format(generatedAt), 0.82, 0.88, 0.87);

        double y = top - 78;
        // Recipient / Sender meta
        drawText(s, "F2", 9, MARGIN, y, "Prepared for: ", 0.25, 0.30, 0.30);
        drawText(s, "F1", 9, MARGIN + 66, y, recipientPhone, 0.07, 0.16, 0.15);
        drawText(s, "F2", 9, MARGIN + 260, y, "Shared by: ", 0.25, 0.30, 0.30);
        drawText(s, "F1", 9, MARGIN + 314, y, senderPhone, 0.07, 0.16, 0.15);
        y -= 16;

        if (note != null && !note.isBlank()) {
            drawText(s, "F2", 8.5, MARGIN, y, "Note: ", 0.25, 0.30, 0.30);
            drawText(s, "F1", 8.5, MARGIN + 28, y, truncate(note.trim(), 90), 0.30, 0.35, 0.35);
            y -= 16;
        }

        // Summary cards row
        double cardTop = y - 6;
        double cardH = 48;
        double gap = 12;
        double cardW = (TABLE_WIDTH - 2 * gap) / 3.0;

        drawCard(s, MARGIN, cardTop - cardH, cardW, cardH, "TOTAL EXPENSES", formatRs(totalAmount),
                0.96, 0.97, 0.97, 0.07, 0.16, 0.15);
        drawCard(s, MARGIN + cardW + gap, cardTop - cardH, cardW, cardH, "YOUR INDIVIDUAL SHARE", formatRs(splitShareAmount),
                0.90, 0.96, 0.95, 0.06, 0.45, 0.40);
        drawCard(s, MARGIN + 2 * (cardW + gap), cardTop - cardH, cardW, cardH, "EXPENSE ENTRIES", String.valueOf(expenseCount),
                0.96, 0.97, 0.97, 0.07, 0.16, 0.15);

        y = cardTop - cardH - 22;
        drawText(s, "F2", 10.5, MARGIN, y, "All Expenses Breakdown", 0.07, 0.16, 0.15);
        return y - 10;
    }

    private double startContinuationPage(StringBuilder s, String recipientPhone) {
        double top = PAGE_HEIGHT - MARGIN;
        drawText(s, "F2", 11, MARGIN, top - 12, "RoomRentExpense Calculator — Statement (cont.)", 0.07, 0.16, 0.15);
        drawText(s, "F1", 8.5, TABLE_RIGHT - 150, top - 12, "For: " + recipientPhone, 0.35, 0.40, 0.40);
        return top - 28;
    }

    private double drawTableHeader(StringBuilder s, double y) {
        double h = 22;
        fillRect(s, MARGIN, y - h, TABLE_WIDTH, h, 0.07, 0.16, 0.15);
        double textY = y - 14.5;
        drawText(s, "F2", 7.8, COL_TITLE, textY, "TITLE", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_CATEGORY, textY, "CATEGORY", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_DATE, textY, "DATE", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_PAID_BY, textY, "PAID BY", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_AMOUNT, textY, "AMOUNT", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_SPLIT, textY, "SPLIT", 1, 1, 1);
        drawText(s, "F2", 7.8, COL_SHARE, textY, "YOUR SHARE", 1, 1, 1);
        return y - h;
    }

    private void drawCard(StringBuilder s, double x, double y, double w, double h,
                          String label, String value,
                          double bgR, double bgG, double bgB,
                          double valR, double valG, double valB) {
        fillRect(s, x, y, w, h, bgR, bgG, bgB);
        strokeRect(s, x, y, w, h, 0.82, 0.87, 0.86, 0.7);
        drawText(s, "F2", 7, x + 12, y + h - 15, label, 0.40, 0.45, 0.45);
        drawText(s, "F2", 13.5, x + 12, y + 12, value, valR, valG, valB);
    }

    private void drawFooter(StringBuilder s, int pageNum) {
        drawLine(s, MARGIN, 40, TABLE_RIGHT, 40, 0.85, 0.88, 0.88, 0.5);
        drawText(s, "F1", 7.5, MARGIN, 28, "RoomRentExpense Calculator — Individual Share PDF Receipt", 0.45, 0.48, 0.48);
        drawText(s, "F1", 7.5, TABLE_RIGHT - 42, 28, "Page " + pageNum, 0.45, 0.48, 0.48);
    }

    private void fillRect(StringBuilder s, double x, double y, double w, double h, double r, double g, double b) {
        s.append(String.format(java.util.Locale.US, "%.2f %.2f %.2f rg %.2f %.2f %.2f %.2f re f\n", r, g, b, x, y, w, h));
    }

    private void strokeRect(StringBuilder s, double x, double y, double w, double h, double r, double g, double b, double lw) {
        s.append(String.format(java.util.Locale.US, "%.2f w %.2f %.2f %.2f RG %.2f %.2f %.2f %.2f re S\n", lw, r, g, b, x, y, w, h));
    }

    private void drawLine(StringBuilder s, double x1, double y1, double x2, double y2, double r, double g, double b, double lw) {
        s.append(String.format(java.util.Locale.US, "%.2f w %.2f %.2f %.2f RG %.2f %.2f m %.2f %.2f l S\n", lw, r, g, b, x1, y1, x2, y2));
    }

    private void drawText(StringBuilder s, String font, double size, double x, double y, String text, double r, double g, double b) {
        s.append(String.format(java.util.Locale.US, "%.2f %.2f %.2f rg BT /%s %.2f Tf %.2f %.2f Td (%s) Tj ET\n",
                r, g, b, font, size, x, y, escapePdf(text)));
    }

    private String formatRs(BigDecimal amount) {
        BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
        return "Rs. " + scaled.toPlainString();
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        String clean = toAscii(text.replace('\n', ' ').replace('\r', ' ').trim());
        if (clean.length() <= maxLen) return clean;
        return clean.substring(0, Math.max(0, maxLen - 3)) + "...";
    }

    private String toAscii(String input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder(input.length());
        for (char c : input.toCharArray()) {
            if (c >= 32 && c <= 126) {
                out.append(c);
            } else if (c == '\u20B9') {
                out.append("Rs.");
            } else if (c == '\u2014' || c == '\u2013') {
                out.append('-');
            } else {
                out.append(' ');
            }
        }
        return out.toString();
    }

    private String escapePdf(String text) {
        String ascii = toAscii(text);
        return ascii.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }

    private byte[] assemblePdf(List<String> pageStreams) {
        // Object layout:
        // 1: Catalog, 2: Pages, 3: Helvetica (F1), 4: Helvetica-Bold (F2)
        // For each page i: pageObjId = 5 + i*2, contentObjId = 6 + i*2
        List<byte[]> objects = new ArrayList<>();
        int pageCount = pageStreams.size();
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) {
            kids.append(5 + i * 2).append(" 0 R ");
        }

        objects.add("<< /Type /Catalog /Pages 2 0 R >>".getBytes(StandardCharsets.US_ASCII));
        objects.add(("<< /Type /Pages /Kids [ " + kids + "] /Count " + pageCount + " >>").getBytes(StandardCharsets.US_ASCII));
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".getBytes(StandardCharsets.US_ASCII));
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>".getBytes(StandardCharsets.US_ASCII));

        for (int i = 0; i < pageCount; i++) {
            int contentId = 6 + i * 2;
            byte[] streamBytes = pageStreams.get(i).getBytes(StandardCharsets.ISO_8859_1);
            String pageDict = String.format(java.util.Locale.US,
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %.2f %.2f] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents %d 0 R >>",
                    PAGE_WIDTH, PAGE_HEIGHT, contentId);
            objects.add(pageDict.getBytes(StandardCharsets.US_ASCII));

            ByteArrayOutputStream contentOut = new ByteArrayOutputStream();
            byte[] header = ("<< /Length " + streamBytes.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII);
            contentOut.writeBytes(header);
            contentOut.writeBytes(streamBytes);
            contentOut.writeBytes("\nendstream".getBytes(StandardCharsets.US_ASCII));
            objects.add(contentOut.toByteArray());
        }

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".getBytes(StandardCharsets.ISO_8859_1));

        List<Integer> offsets = new ArrayList<>();
        offsets.add(0); // obj 0
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(pdf.size());
            pdf.writeBytes(((i + 1) + " 0 obj\n").getBytes(StandardCharsets.US_ASCII));
            pdf.writeBytes(objects.get(i));
            pdf.writeBytes("\nendobj\n".getBytes(StandardCharsets.US_ASCII));
        }

        int xrefPos = pdf.size();
        pdf.writeBytes(("xref\n0 " + (objects.size() + 1) + "\n").getBytes(StandardCharsets.US_ASCII));
        pdf.writeBytes("0000000000 65535 f \n".getBytes(StandardCharsets.US_ASCII));
        for (int i = 1; i <= objects.size(); i++) {
            pdf.writeBytes(String.format(java.util.Locale.US, "%010d 00000 n \n", offsets.get(i)).getBytes(StandardCharsets.US_ASCII));
        }
        pdf.writeBytes(String.format(java.util.Locale.US,
                "trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n",
                objects.size() + 1, xrefPos).getBytes(StandardCharsets.US_ASCII));
        return pdf.toByteArray();
    }
}
