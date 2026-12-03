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
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes profile pictures into the uploads folder. The database only keeps the link
 * returned by {@link #save}.
 */
@Component
public class ProfilePictureStorage {

    public static final String FOLDER = "profile-pictures";
    public static final String URL_PREFIX = "/uploads/" + FOLDER + "/";

    private static final int MAX_SIDE = 256;
    private static final int MAX_SOURCE_SIDE = 4096;
    private static final int MAX_DATA_LENGTH = 4 * 1024 * 1024;
    private static final Pattern DATA_URL = Pattern.compile("^data:image/(?:jpeg|jpg|png);base64,");

    private final String uploadDir;

    public ProfilePictureStorage(@Value("${app.upload-dir}") String uploadDir) {
        this.uploadDir = uploadDir;
    }

    /**
     * Stores a "data:image/...;base64," value as a JPG no larger than 256 px.
     *
     * @return the link to put in the database
     * @throws ApiException if the value is not a usable JPG or PNG image
     */
    public String save(String dataUrl) {
        BufferedImage image = decode(dataUrl);
        // File names are random because /uploads is readable by anyone who knows the link.
        String fileName = UUID.randomUUID() + ".jpg";
        try {
            Path folder = Paths.get(uploadDir, FOLDER).toAbsolutePath().normalize();
            Files.createDirectories(folder);
            double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(image.getWidth(), image.getHeight()));
            Thumbnails.of(onWhite(image)).scale(scale).outputFormat("jpg").outputQuality(0.85f)
                    .toFile(folder.resolve(fileName).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save profile picture", e);
        }
        return URL_PREFIX + fileName;
    }

    private static BufferedImage decode(String dataUrl) {
        Matcher header = DATA_URL.matcher(dataUrl);
        if (!header.find()) {
            throw ApiException.badRequest("Profile picture must be a JPG or PNG image.");
        }
        if (dataUrl.length() > MAX_DATA_LENGTH) {
            throw ApiException.badRequest("Profile picture is too large.");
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
                            throw ApiException.badRequest("Profile picture is too large.");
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
        throw ApiException.badRequest("Could not read the profile picture.");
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
