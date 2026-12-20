package in.aquarent.billing;

import in.aquarent.documents.DocumentImages;
import in.aquarent.documents.PdfPage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import javax.imageio.ImageIO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
class FinancialDocumentsController {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final String[] BASIC = {"", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
    private final BillingController bills;
    private final PaymentController payments;
    private final JdbcClient jdbc;

    FinancialDocumentsController(BillingController bills, PaymentController payments, JdbcClient jdbc) {
        this.bills = bills;
        this.payments = payments;
        this.jdbc = jdbc;
    }

    @GetMapping("/bills/{id}/pdf")
    ResponseEntity<byte[]> invoice(@PathVariable long id) throws IOException {
        var invoice = bills.detail(id);
        var bill = invoice.bill();
        JsonNode snapshot = invoice.snapshot();
        boolean gu = snapshot.path("locale").asString().equals("gu");
        try (var pdf = new PdfPage()) {
            start(pdf, snapshot, gu ? "ભાડાનું બિલ" : "Rental invoice", bill.number());
            pdf.row(gu ? "બિલ તારીખ" : "Invoice date", DATE.format(bill.generatedOn()));
            pdf.row(gu ? "બિલ સમયગાળો" : "Rental period", DATE.format(bill.periodStart()) + " – " + DATE.format(bill.periodEnd()));
            pdf.row(gu ? "ચુકવણીની મુદત" : "Due date", DATE.format(bill.dueOn()));
            pdf.row(gu ? "RO મશીન / કરાર" : "RO machine / agreement", value(snapshot, "machineCode") + " / " + value(snapshot, "rentalCode"));
            pdf.section(gu ? "ચાર્જ" : "Charges");
            pdf.row(gu ? "ભાડું" : "Rent", inr(bill.rent()));
            pdf.row(gu ? "વધારાના ચાર્જ" : "Additional charges", inr(bill.additional()));
            pdf.row(gu ? "છૂટ" : "Discount", inr(bill.discount()));
            if (bill.tax().signum() > 0) {
                pdf.row(value(snapshot, "taxLabel").isBlank() ? (gu ? "કર" : "Tax") : value(snapshot, "taxLabel"), inr(bill.tax()));
            }
            pdf.row(gu ? "નવા ચાર્જ" : "New charges", inr(bill.total()));
            pdf.row(gu ? "અગાઉની બાકી રકમ" : "Earlier dues at issue", inr(bill.previousOutstanding()));
            pdf.row(gu ? "બિલ બનાવ્યું ત્યારે કુલ બાકી" : "Account payable at issue", inr(bill.total().add(bill.previousOutstanding())));
            pdf.text(words(bill.total().add(bill.previousOutstanding())));
            pdf.row(gu ? "ચૂકવેલી રકમ" : "Paid", inr(bill.paid()));
            pdf.row(gu ? "બિલ જમા" : "Bill credit", inr(bill.credited()));
            pdf.row(gu ? "આ બિલની બાકી" : "Remaining on this bill", inr(bill.remaining()));
            if (bill.status().equals("CANCELLED")) {
                pdf.row(gu ? "રદ" : "Cancelled", bill.cancellationReason());
            }
            pdf.text(value(snapshot, "paymentInstructions"));
            String upi = value(snapshot, "upiId");
            if (!upi.isBlank() && bill.remaining().signum() > 0) {
                pdf.row("UPI", upi);
                String link = "upi://pay?pa=" + URLEncoder.encode(upi, StandardCharsets.UTF_8)
                        + "&pn=" + URLEncoder.encode(value(snapshot, "businessName"), StandardCharsets.UTF_8)
                        + "&am=" + bill.remaining().toPlainString() + "&cu=INR";
                pdf.image(DocumentImages.qr(link, 190), 190, 190);
            }
            pdf.text(value(snapshot, "footer"));
            return download(bill.number() + ".pdf", pdf.finish());
        }
    }

    @GetMapping("/payments/{id}/pdf")
    ResponseEntity<byte[]> receipt(@PathVariable long id) throws IOException {
        var receipt = payments.receipt(id);
        var payment = receipt.payment();
        JsonNode snapshot = receipt.snapshot();
        boolean gu = value(snapshot, "locale").equals("gu");
        try (var pdf = new PdfPage()) {
            String title = switch (payment.entryType()) {
                case "REFUND" -> gu ? "પરત ચૂકવણીની રસીદ" : "Advance refund receipt";
                case "REVERSAL" -> gu ? "ઉલટ નોંધ" : "Payment reversal";
                default -> gu ? "ચુકવણીની રસીદ" : "Payment receipt";
            };
            start(pdf, snapshot, title, payment.number());
            pdf.row(gu ? "ચુકવણી તારીખ" : "Payment date", DATE.format(payment.receivedOn()));
            pdf.row(gu ? "રીત" : "Method", payment.method());
            pdf.row(gu ? "રકમ" : "Amount", inr(payment.amount()));
            pdf.text(words(payment.amount()));
            pdf.row(gu ? "સંદર્ભ" : "Reference", payment.reference());
            pdf.text(payment.notes());
            if (!snapshot.path("allocations").isEmpty()) {
                pdf.section(gu ? "બિલમાં લાગુ ચૂકવણી" : "Bill allocations");
                for (JsonNode allocation : snapshot.path("allocations")) {
                    pdf.row(value(allocation, "billNumber"), inr(allocation.path("amount").asDecimal()));
                }
            }
            pdf.row(gu ? "બાકી" : "Outstanding at issue", inr(snapshot.path("outstandingAtIssue").asDecimal()));
            pdf.row(gu ? "અગાઉની રકમ" : "Advance credit at issue", inr(snapshot.path("advanceAtIssue").asDecimal()));
            return download(payment.number() + ".pdf", pdf.finish());
        }
    }

    private void start(PdfPage pdf, JsonNode snapshot, String title, String number) throws IOException {
        long logoId = snapshot.path("logoId").asLong(0);
        if (logoId > 0) {
            var logo = jdbc.sql("select data from record_attachment where id = ? and record_type = 'LOGO'")
                    .param(logoId).query(byte[].class).optional();
            if (logo.isPresent()) {
                var picture = ImageIO.read(new ByteArrayInputStream(logo.get()));
                if (picture != null) {
                    double scale = Math.min(170.0 / picture.getWidth(), 100.0 / picture.getHeight());
                    pdf.image(picture, Math.max(1, (int) (picture.getWidth() * scale)), Math.max(1, (int) (picture.getHeight() * scale)));
                }
            }
        }
        pdf.heading(value(snapshot, "businessName"), title + "   " + number);
        pdf.text(value(snapshot, "businessAddress"));
        pdf.text((value(snapshot, "businessMobile") + "  " + value(snapshot, "businessEmail")).strip());
        pdf.space();
        pdf.text(value(snapshot, "customerName") + "   " + value(snapshot, "customerCode"));
        pdf.text(value(snapshot, "customerAddress"));
        pdf.text(value(snapshot, "customerMobile"));
    }

    private static String value(JsonNode node, String name) {
        return node.path(name).asString("");
    }

    private static String inr(BigDecimal value) {
        return "₹" + value.setScale(2).toPlainString();
    }

    private static String words(BigDecimal value) {
        long paisa = value.movePointRight(2).longValueExact();
        long rupees = paisa / 100;
        long fractions = paisa % 100;
        return "Rupees " + (rupees == 0 ? "zero" : integerWords(rupees))
                + (fractions > 0 ? " and " + integerWords(fractions) + " paise" : "") + " only";
    }

    private static String integerWords(long value) {
        if (value < 20) return BASIC[(int) value];
        if (value < 100) return (TENS[(int) (value / 10)] + " " + BASIC[(int) (value % 10)]).strip();
        if (value < 1_000) return group(value, 100, "hundred");
        if (value < 100_000) return group(value, 1_000, "thousand");
        if (value < 10_000_000) return group(value, 100_000, "lakh");
        return group(value, 10_000_000, "crore");
    }

    private static String group(long value, long divisor, String unit) {
        return (integerWords(value / divisor) + " " + unit + " " + integerWords(value % divisor)).strip();
    }

    private static ResponseEntity<byte[]> download(String filename, byte[] contents) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(contents);
    }
}
