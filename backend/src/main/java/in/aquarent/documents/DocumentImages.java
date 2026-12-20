package in.aquarent.documents;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

public final class DocumentImages {
    private DocumentImages() {}

    public static BufferedImage qr(String value, int size) {
        try {
            var matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size);
            var image = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xffffff);
                }
            }
            return image;
        } catch (WriterException failure) {
            throw new IllegalArgumentException("Could not render QR label", failure);
        }
    }

    public static byte[] png(BufferedImage image) throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
