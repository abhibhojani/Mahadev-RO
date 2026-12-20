package in.aquarent.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;

class PdfPageTest {
    @Test
    void rendersGujaratiAndQrIntoAnA4Pdf() throws Exception {
        try (var writer = new PdfPage()) {
            writer.heading("એક્વા ભાડા સેવા", "માસિક ચૂકવણીની રસીદ");
            writer.row("રકમ", "₹500.00");
            writer.image(DocumentImages.qr("https://example.test/machines/1", 120), 120, 120);
            try (var output = Loader.loadPDF(writer.finish())) {
                assertThat(output.getNumberOfPages()).isEqualTo(1);
            }
        }
    }
}
