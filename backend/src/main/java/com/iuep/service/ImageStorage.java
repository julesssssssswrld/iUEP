package com.iuep.service;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes every uploaded image into the uploads folder as a JPG, cropped and sized for what it is.
 * The database only keeps the link returned by {@link #save}.
 */
@Component
public class ImageStorage {

    public enum Upload {
        ID_PHOTO("ID Photo", "id-applications", true, 800, 0.8f),
        COR("COR", "id-applications", false, 1600, 0.8f),
        PROFILE_PICTURE("Profile picture", "profile-pictures", true, 256, 0.85f);

        private final String label;
        private final String folder;
        private final boolean square;
        private final int maxSide;
        private final float quality;

        Upload(String label, String folder, boolean square, int maxSide, float quality) {
            this.label = label;
            this.folder = folder;
            this.square = square;
            this.maxSide = maxSide;
            this.quality = quality;
        }

        public String label() {
            return label;
        }

        public String folder() {
            return folder;
        }
    }

    private static final int MAX_SOURCE_SIDE = 4096;
    private static final int MAX_DATA_LENGTH = 4 * 1024 * 1024;
    private static final Pattern DATA_URL = Pattern.compile("^data:image/(?:jpeg|jpg|png);base64,");

    private final String uploadDir;

    public ImageStorage(@Value("${app.upload-dir}") String uploadDir) {
        this.uploadDir = uploadDir;
    }

    /**
     * Stores a "data:image/...;base64," value under the given file name.
     *
     * @return the link to put in the database
     * @throws ApiException if the value is not a usable JPG or PNG image
     */
    public String save(String dataUrl, Upload upload, String fileName) {
        BufferedImage image = decode(dataUrl, upload);
        if (upload.square) image = centerSquare(image);
        double scale = Math.min(1.0, (double) upload.maxSide / Math.max(image.getWidth(), image.getHeight()));
        try {
            Path folder = Paths.get(uploadDir, upload.folder).toAbsolutePath().normalize();
            Files.createDirectories(folder);
            Thumbnails.of(onWhite(image)).scale(scale).outputFormat("jpg").outputQuality(upload.quality)
                    .toFile(folder.resolve(fileName).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save " + upload.label, e);
        }
        return "/uploads/" + upload.folder + "/" + fileName;
    }

    private static BufferedImage decode(String dataUrl, Upload upload) {
        Matcher header = DATA_URL.matcher(dataUrl);
        if (!header.find()) {
            throw ApiException.badRequest(upload.label + " must be a JPG or PNG image.");
        }
        String tooLarge = upload.label + " is too large.";
        if (dataUrl.length() > MAX_DATA_LENGTH) {
            throw ApiException.badRequest(tooLarge);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(header.end()));
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (readers.hasNext()) {
                    ImageReader reader = readers.next();
                    try {
                        reader.setInput(in);
                        // Check the dimensions before decoding, so a tiny file cannot claim a huge image.
                        if (reader.getWidth(0) > MAX_SOURCE_SIDE || reader.getHeight(0) > MAX_SOURCE_SIDE) {
                            throw ApiException.badRequest(tooLarge);
                        }
                        return reader.read(0);
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            // Not valid base64, or a damaged image: reported below.
        }
        throw ApiException.badRequest(upload.label + " could not be read.");
    }

    private static BufferedImage centerSquare(BufferedImage image) {
        int side = Math.min(image.getWidth(), image.getHeight());
        return image.getSubimage((image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side);
    }

    /** JPG has no transparency, so transparent areas of a PNG become white. */
    private static BufferedImage onWhite(BufferedImage source) {
        BufferedImage flat = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = flat.createGraphics();
        graphics.drawImage(source, 0, 0, Color.WHITE, null);
        graphics.dispose();
        return flat;
    }
}
