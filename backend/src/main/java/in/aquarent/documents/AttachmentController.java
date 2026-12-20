package in.aquarent.documents;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/attachments")
class AttachmentController {
    private static final int MAX_UPLOAD = 5 * 1024 * 1024;
    private final JdbcClient jdbc;
    private final Business business;

    AttachmentController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping("/{type}/{record}")
    List<Attachment> list(@PathVariable Type type, @PathVariable long record) {
        validateRecord(type, record);
        return jdbc.sql("""
                select id, media_type, created_at from record_attachment where record_type = ? and record_id = ?
                order by id desc limit 15
                """).params(type.name(), record).query(Attachment.class).list();
    }

    @PostMapping(value = "/{type}/{record}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Attachment upload(@PathVariable Type type, @PathVariable long record, @RequestParam("file") MultipartFile file) throws IOException {
        validateRecord(type, record);
        if (file.isEmpty() || file.getSize() > MAX_UPLOAD) throw invalid("invalid_attachment");
        String mediaType;
        byte[] contents;
        if (type == Type.EXPENSE && hasPdfHeader(file)) {
            contents = file.getBytes();
            mediaType = MediaType.APPLICATION_PDF_VALUE;
        } else {
            contents = image(file);
            mediaType = MediaType.IMAGE_PNG_VALUE;
        }
        if (contents.length > 6 * 1024 * 1024) throw invalid("image_too_large");
        var result = jdbc.sql("""
                insert into record_attachment (record_type, record_id, media_type, data)
                values (?, ?, ?, ?) returning id, media_type, created_at
                """).params(type.name(), record, mediaType, contents).query(Attachment.class).single();
        business.audit("ATTACHMENT_ADDED", type.name().toLowerCase(Locale.ROOT), record);
        return result;
    }

    @GetMapping("/file/{id}")
    ResponseEntity<byte[]> download(@PathVariable long id) {
        var file = jdbc.sql("select media_type, data from record_attachment where id = ?")
                .param(id).query(Contents.class).optional().orElseThrow(Business::missing);
        boolean picture = file.mediaType().equals(MediaType.IMAGE_PNG_VALUE);
        String name = "aquarent-" + id + (picture ? ".png" : ".pdf");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, (picture ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename(name).build().toString())
                .body(file.data());
    }

    private void validateRecord(Type type, long id) {
        String table = switch (type) {
            case MACHINE -> "machine";
            case SERVICE -> "service_record";
            case EXPENSE -> "expense";
            case LOGO -> "business_settings";
        };
        if (!jdbc.sql("select exists (select 1 from " + table + " where id = ?)").param(id).query(Boolean.class).single()) {
            throw missing();
        }
    }

    private static boolean hasPdfHeader(MultipartFile file) throws IOException {
        try (var input = file.getInputStream()) {
            return Arrays.equals(input.readNBytes(5), new byte[] {'%', 'P', 'D', 'F', '-'});
        }
    }

    private static byte[] image(MultipartFile file) throws IOException {
        try (var input = file.getInputStream(); var image = ImageIO.createImageInputStream(input)) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) throw invalid("invalid_attachment");
            var reader = readers.next();
            try {
                if (!List.of("png", "jpeg").contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw invalid("invalid_attachment");
                }
                reader.setInput(image, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096 || (long) width * height > 12_000_000) {
                    throw invalid("image_too_large");
                }
                return DocumentImages.png(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    enum Type { MACHINE, SERVICE, EXPENSE, LOGO }
    record Attachment(long id, String mediaType, OffsetDateTime createdAt) {}
    private record Contents(String mediaType, byte[] data) {}
}
