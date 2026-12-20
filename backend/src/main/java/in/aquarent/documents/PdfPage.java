package in.aquarent.documents;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.AttributedString;
import java.util.Objects;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

public final class PdfPage implements AutoCloseable {
    private static final int WIDTH = 1100;
    private static final int HEIGHT = 1556;
    private static final int EDGE = 68;
    private static final Color BLUE = new Color(37, 99, 235);
    private static final Color INK = new Color(30, 41, 59);
    private static final Font FONT = loadFont();

    private final PDDocument document = new PDDocument();
    private BufferedImage image;
    private Graphics2D graphic;
    private int y;

    public PdfPage() {
        newPage();
    }

    public void heading(String title, String subtitle) throws IOException {
        text(title, 46, BLUE);
        text(subtitle, 26, INK);
        space();
    }

    public void text(String value) throws IOException {
        text(value, 25, INK);
    }

    public void section(String title) throws IOException {
        space();
        ensureSpace(120);
        text(title, 31, BLUE);
    }

    public void row(String label, String value) throws IOException {
        text(label + "   " + value);
    }

    public void image(BufferedImage picture, int width, int height) throws IOException {
        ensureSpace(height + 14);
        graphic.drawImage(picture, EDGE, y, width, height, null);
        y += height + 14;
    }

    public void space() {
        y += 20;
    }

    public byte[] finish() throws IOException {
        flushPage();
        var output = new ByteArrayOutputStream();
        document.save(output);
        return output.toByteArray();
    }

    private void text(String value, int size, Color color) throws IOException {
        if (value == null || value.isBlank()) {
            return;
        }
        for (String line : value.split("\\R")) {
            if (line.isBlank()) {
                y += size;
                continue;
            }
            var attributed = new AttributedString(line);
            attributed.addAttribute(TextAttribute.FONT, FONT.deriveFont((float) size));
            var iterator = attributed.getIterator();
            var layout = new LineBreakMeasurer(iterator, graphic.getFontRenderContext());
            while (layout.getPosition() < iterator.getEndIndex()) {
                var segment = layout.nextLayout(WIDTH - EDGE * 2);
                ensureSpace(size * 2);
                graphic.setColor(color);
                y += (int) Math.ceil(segment.getAscent());
                segment.draw(graphic, EDGE, y);
                y += (int) Math.ceil(segment.getDescent() + segment.getLeading()) + 7;
            }
        }
    }

    private void ensureSpace(int height) throws IOException {
        if (y + height > HEIGHT - EDGE) {
            flushPage();
            newPage();
        }
    }

    private void newPage() {
        image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        graphic = image.createGraphics();
        graphic.setColor(Color.WHITE);
        graphic.fillRect(0, 0, WIDTH, HEIGHT);
        graphic.setColor(BLUE);
        graphic.fillRect(0, 0, WIDTH, 16);
        graphic.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphic.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        graphic.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        y = EDGE;
    }

    private void flushPage() throws IOException {
        graphic.dispose();
        graphic = null;
        var page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        try (var stream = new PDPageContentStream(document, page)) {
            var bitmap = LosslessFactory.createFromImage(document, image);
            stream.drawImage(bitmap, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
        }
    }

    @Override
    public void close() throws IOException {
        if (graphic != null) {
            graphic.dispose();
        }
        document.close();
    }

    private static Font loadFont() {
        try (var input = Objects.requireNonNull(PdfPage.class.getResourceAsStream("/fonts/NotoSansGujarati.ttf"))) {
            return Font.createFont(Font.TRUETYPE_FONT, input);
        } catch (Exception failure) {
            throw new IllegalStateException("Bundled Gujarati font is not readable", failure);
        }
    }
}
