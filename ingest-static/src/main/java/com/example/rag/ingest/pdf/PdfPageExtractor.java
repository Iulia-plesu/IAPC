package com.example.rag.ingest.pdf;

import com.example.rag.ingest.IngestException;
import com.example.rag.ingest.model.PageText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads a PDF page by page so every chunk can carry its page number.
 *
 * <p>Text is read in content-stream order (sortByPosition = false). For multi-column
 * documents this normally keeps each column together instead of mixing lines of
 * neighbouring columns.
 *
 * <p>Inside one line, a horizontal gap wider than {@link #CELL_GAP_EM} times the font size is
 * written as a tab. Table cells are separated by such gaps, so the chunker can recognise
 * the row and store it as {@code a | b | c} instead of {@code a b c}.
 */
@Component
public class PdfPageExtractor {

    private static final Logger log = LoggerFactory.getLogger(PdfPageExtractor.class);

    public List<PageText> extract(Path file) {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            PDFTextStripper stripper = new CellAwareStripper();
            stripper.setSortByPosition(false);
            int pageCount = document.getNumberOfPages();
            List<PageText> pages = new ArrayList<>(pageCount);
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                // The stripper writes its word separator before our tab: keep only the tab.
                pages.add(new PageText(page, stripper.getText(document).replace(" \t", "\t")));
            }
            log.info("Extracted {} pages from {}", pageCount, file.getFileName());
            return pages;
        } catch (IOException e) {
            log.error("Cannot read PDF {}: {}", file.getFileName(), e.getMessage());
            throw new IngestException("Cannot read PDF " + file.getFileName() + ": " + e.getMessage(), e);
        }
    }

    /** Gap (in multiples of the font size) between two words of a line that marks a new table cell. */
    static final float CELL_GAP_EM = 1.0f;

    /** Writes a tab before a word that starts far to the right of the previous word on the same line. */
    private static final class CellAwareStripper extends PDFTextStripper {

        private float lastEndX = Float.NaN;
        private float lastY = Float.NaN;

        @Override
        protected void writeString(String text, List<TextPosition> positions) throws IOException {
            if (!positions.isEmpty()) {
                TextPosition first = positions.get(0);
                TextPosition last = positions.get(positions.size() - 1);
                float fontSize = Math.max(first.getFontSizeInPt(), 1f);
                boolean sameLine = !Float.isNaN(lastY) && Math.abs(first.getYDirAdj() - lastY) < fontSize / 2;
                if (sameLine && first.getXDirAdj() - lastEndX > CELL_GAP_EM * fontSize) {
                    output.write('\t');
                }
                lastEndX = last.getXDirAdj() + last.getWidthDirAdj();
                lastY = last.getYDirAdj();
            }
            super.writeString(text, positions);
        }

        @Override
        protected void writeLineSeparator() throws IOException {
            lastEndX = Float.NaN;
            lastY = Float.NaN;
            super.writeLineSeparator();
        }
    }
}
