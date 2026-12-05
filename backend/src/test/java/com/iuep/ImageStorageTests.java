package com.iuep;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.service.ImageStorage;
import com.iuep.service.ImageStorage.Upload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The conversion every uploaded image goes through before it is stored. */
class ImageStorageTests {

    @TempDir
    Path uploads;

    private ImageStorage images() {
        return new ImageStorage(uploads.toString());
    }

    private static String dataUrl(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private static String transparentPng(int width, int height) throws IOException {
        return dataUrl(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB));
    }

    private Path fileFor(String link) {
        return uploads.resolve(link.substring("/uploads/".length()));
    }

    private BufferedImage store(String dataUrl, Upload upload) throws IOException {
        return ImageIO.read(fileFor(images().save(dataUrl, upload, "test.jpg")).toFile());
    }

    private void assertSize(Upload upload, int width, int height, int storedWidth, int storedHeight) throws IOException {
        BufferedImage stored = store(transparentPng(width, height), upload);
        assertThat(stored.getWidth()).isEqualTo(storedWidth);
        assertThat(stored.getHeight()).isEqualTo(storedHeight);
    }

    @Test
    void idPhotoIsCroppedSquareAndLimitedTo800() throws IOException {
        assertSize(Upload.ID_PHOTO, 1200, 900, 800, 800);
        assertSize(Upload.ID_PHOTO, 900, 1200, 800, 800);
        assertSize(Upload.ID_PHOTO, 300, 200, 200, 200);
    }

    @Test
    void squareCropKeepsTheMiddle() throws IOException {
        BufferedImage thirds = new BufferedImage(900, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = thirds.createGraphics();
        Color[] colors = {Color.RED, Color.GREEN, Color.BLUE};
        for (int i = 0; i < colors.length; i++) {
            graphics.setColor(colors[i]);
            graphics.fillRect(i * 300, 0, 300, 300);
        }
        graphics.dispose();

        BufferedImage stored = store(dataUrl(thirds), Upload.ID_PHOTO);

        assertThat(stored.getWidth()).isEqualTo(300);
        assertThat(stored.getHeight()).isEqualTo(300);
        for (int x : new int[]{10, 290}) {
            Color pixel = new Color(stored.getRGB(x, 150));
            assertThat(pixel.getGreen()).isGreaterThan(200);
            assertThat(pixel.getRed()).isLessThan(60);
            assertThat(pixel.getBlue()).isLessThan(60);
        }
    }

    @Test
    void corKeepsItsShapeUpTo1600() throws IOException {
        assertSize(Upload.COR, 3200, 1000, 1600, 500);
        assertSize(Upload.COR, 1000, 3200, 500, 1600);
        assertSize(Upload.COR, 400, 300, 400, 300);
    }

    @Test
    void profilePictureIsSquareAndLimitedTo256() throws IOException {
        assertSize(Upload.PROFILE_PICTURE, 600, 400, 256, 256);
        assertSize(Upload.PROFILE_PICTURE, 40, 40, 40, 40);
    }

    @ParameterizedTest
    @EnumSource(Upload.class)
    void transparentPngBecomesWhiteJpeg(Upload upload) throws IOException {
        String link = images().save(transparentPng(60, 40), upload, "test.jpg");

        assertThat(link).isEqualTo("/uploads/" + upload.folder() + "/test.jpg");
        assertThat(Files.readAllBytes(fileFor(link))).startsWith((byte) 0xFF, (byte) 0xD8);
        Color corner = new Color(ImageIO.read(fileFor(link).toFile()).getRGB(0, 0));
        assertThat(Math.min(corner.getRed(), Math.min(corner.getGreen(), corner.getBlue())))
                .isGreaterThanOrEqualTo(250);
    }

    @ParameterizedTest
    @EnumSource(Upload.class)
    void badInputIsRejectedNamingTheUpload(Upload upload) throws IOException {
        String format = upload.label() + " must be a JPG or PNG image.";
        String unreadable = upload.label() + " could not be read.";
        String tooLarge = upload.label() + " is too large.";

        assertRejected("data:text/html;base64,AAAA", upload, format);
        assertRejected("data:image/png;base64,AAAA", upload, unreadable);
        assertRejected("data:image/png;base64,%%%", upload, unreadable);
        assertRejected(transparentPng(5000, 10), upload, tooLarge);
        assertRejected("data:image/png;base64," + "A".repeat(4 * 1024 * 1024), upload, tooLarge);

        try (Stream<Path> files = Files.walk(uploads)) {
            assertThat(files.filter(Files::isRegularFile)).isEmpty();
        }
    }

    private void assertRejected(String dataUrl, Upload upload, String message) {
        assertThatThrownBy(() -> images().save(dataUrl, upload, "test.jpg"))
                .isInstanceOf(ApiException.class)
                .hasMessage(message);
    }
}
