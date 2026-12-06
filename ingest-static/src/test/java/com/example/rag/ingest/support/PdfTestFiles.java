package com.example.rag.ingest.support;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Builds small PDFs for tests (ASCII text only). */
public final class PdfTestFiles {

    private PdfTestFiles() {
    }

    /** One text block per page, one line per list entry. */
    public static Path singleColumn(Path target, List<List<String>> pages) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (List<String> lines : pages) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    writeBlock(cs, font, 50, 780, lines);
                }
            }
            doc.save(target.toFile());
        }
        return target;
    }

    /** One page with two columns: the left column is drawn first, then the right one. */
    public static Path twoColumns(Path target, List<String> left, List<String> right) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                writeBlock(cs, font, 50, 780, left);
                writeBlock(cs, font, 320, 780, right);
            }
            doc.save(target.toFile());
        }
        return target;
    }

    /** One page with a heading line and a table; each cell is drawn at its own column position. */
    public static Path table(Path target, String heading, List<List<String>> rows) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                writeBlock(cs, font, 50, 780, List.of(heading));
                float y = 750;
                for (List<String> row : rows) {
                    for (int col = 0; col < row.size(); col++) {
                        cs.beginText();
                        cs.setFont(font, 11);
                        cs.newLineAtOffset(50 + col * 120, y);
                        cs.showText(row.get(col));
                        cs.endText();
                    }
                    y -= 16;
                }
            }
            doc.save(target.toFile());
        }
        return target;
    }

    /** A large single-column document: {@code pages} pages of numbered sentences under numbered headings. */
    public static Path longDocument(Path target, int pages, String topic) throws IOException {
        List<List<String>> content = new java.util.ArrayList<>();
        int sentence = 1;
        for (int p = 1; p <= pages; p++) {
            List<String> lines = new java.util.ArrayList<>();
            lines.add(p + ". Section " + p);
            for (int i = 0; i < 45; i++, sentence++) {
                lines.add("Rule " + sentence + " says the " + topic + " owner must approve change " + sentence + ".");
            }
            content.add(lines);
        }
        return singleColumn(target, content);
    }

    private static void writeBlock(PDPageContentStream cs, PDType1Font font, float x, float y,
                                   List<String> lines) throws IOException {
        cs.beginText();
        cs.setFont(font, 11);
        cs.setLeading(14f);
        cs.newLineAtOffset(x, y);
        for (String line : lines) {
            cs.showText(line);
            cs.newLine();
        }
        cs.endText();
    }
}
