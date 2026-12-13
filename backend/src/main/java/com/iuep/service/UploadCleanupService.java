package com.iuep.service;

import com.iuep.logging.Mask;
import com.iuep.repository.IdApplicationRepository;
import com.iuep.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Scheduled service that scans the uploads directory and removes files that are not
 * referenced by any record in the database (ID applications and profile pictures).
 */
@Service
public class UploadCleanupService {

    private static final Logger log = LoggerFactory.getLogger(UploadCleanupService.class);

    private static final String ID_APP_FOLDER = ImageStorage.Upload.ID_PHOTO.folder();
    private static final String PROFILE_FOLDER = ImageStorage.Upload.PROFILE_PICTURE.folder();
    private static final List<String> FOLDERS = List.of(ID_APP_FOLDER, PROFILE_FOLDER);

    private final IdApplicationRepository appRepo;
    private final UserRepository userRepo;

    @Value("${app.upload-dir}")
    private String uploadDir;

    public UploadCleanupService(IdApplicationRepository appRepo, UserRepository userRepo) {
        this.appRepo = appRepo;
        this.userRepo = userRepo;
    }

    /** Run once on startup after a 30-second delay */
    @PostConstruct
    public void scheduleStartupCleanup() {
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "upload-cleanup-startup");
            t.setDaemon(true);
            return t;
        }).schedule(this::cleanup, 30, TimeUnit.SECONDS);
    }

    /** Run daily at 3 AM */
    @Scheduled(cron = "0 0 3 * * *")
    public void scheduledCleanup() {
        cleanup();
    }

    public void cleanup() {
        // The DB stores links like: /uploads/<folder>/filename.jpg
        cleanFolder(ID_APP_FOLDER, link -> appRepo.existsByPhotoPathOrCorPath(link, link));
        cleanFolder(PROFILE_FOLDER, userRepo::existsByProfilePic);
    }

    private void cleanFolder(String folder, Predicate<String> isReferenced) {
        log.info("[UploadCleanup] Starting orphan file scan of {}...", folder);
        int deleted = 0;
        int scanned = 0;

        File dir = folderPath(folder).toFile();

        if (!dir.exists() || !dir.isDirectory()) {
            log.info("[UploadCleanup] Upload directory does not exist, skipping: {}", dir);
            return;
        }

        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) continue;
            scanned++;

            if (!isReferenced.test("/uploads/" + folder + "/" + file.getName())) {
                if (file.delete()) {
                    deleted++;
                    log.info("[UploadCleanup] Deleted orphan: {}", Mask.ids(file.getName()));
                } else {
                    log.warn("[UploadCleanup] Failed to delete: {}", Mask.ids(file.getName()));
                }
            }
        }

        log.info("[UploadCleanup] Done with {}. Scanned={}, Deleted={}", folder, scanned, deleted);
    }

    private Path folderPath(String folder) {
        return Paths.get(uploadDir, folder).toAbsolutePath().normalize();
    }

    /**
     * Deletes the files behind the given DB links (e.g. "/uploads/id-applications/abc.jpg").
     * Only plain file names directly inside a known upload folder are accepted, so a
     * crafted path (e.g. containing ".." or a sub-folder) can never delete anything else.
     * Null, blank or non-upload values (such as legacy base64 data) are ignored.
     *
     * @return number of files actually deleted
     */
    public int deleteUploads(Collection<String> dbPaths) {
        if (dbPaths == null || dbPaths.isEmpty()) return 0;
        int deleted = 0;

        for (String dbPath : dbPaths) {
            if (dbPath == null) continue;
            String folder = FOLDERS.stream()
                    .filter(name -> dbPath.startsWith("/uploads/" + name + "/"))
                    .findFirst().orElse(null);
            if (folder == null) continue;
            String fileName = dbPath.substring(("/uploads/" + folder + "/").length());
            if (fileName.isEmpty() || fileName.contains("/") || fileName.contains("\\")
                    || fileName.contains("..") || fileName.indexOf('\0') >= 0) {
                log.warn("[UploadCleanup] Refusing to delete suspicious path: {}", Mask.ids(dbPath));
                continue;
            }
            Path dir = folderPath(folder);
            Path target = dir.resolve(fileName).normalize();
            if (!dir.equals(target.getParent())) {
                log.warn("[UploadCleanup] Refusing to delete path outside upload dir: {}", Mask.ids(dbPath));
                continue;
            }
            try {
                if (Files.deleteIfExists(target)) {
                    deleted++;
                    log.info("[UploadCleanup] Deleted upload: {}", Mask.ids(fileName));
                }
            } catch (IOException | SecurityException e) {
                log.warn("[UploadCleanup] Failed to delete {}: {}", Mask.ids(fileName), Mask.ids(e.getMessage()));
            }
        }
        return deleted;
    }
}
