package com.iuep.service;

import com.iuep.entity.IdApplication;
import com.iuep.entity.User;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.IdApplicationRepository;
import com.iuep.repository.UserRepository;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class IdApplicationService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(IdApplicationService.class);

    private final IdApplicationRepository appRepo;
    private final UserRepository userRepo;
    private final NotificationService notificationService;
    private final IdApplicationMapper appMapper;
    private final TransactionTemplate transaction;

    @Value("${app.upload-dir}")
    private String uploadDir;

    public IdApplicationService(IdApplicationRepository appRepo, UserRepository userRepo,
                                NotificationService notificationService, IdApplicationMapper appMapper,
                                TransactionTemplate transaction) {
        this.appRepo = appRepo;
        this.userRepo = userRepo;
        this.notificationService = notificationService;
        this.appMapper = appMapper;
        this.transaction = transaction;
    }

    public Map<String, Object> getLatest(String stuId) {
        var app = appRepo.findFirstByStudentIdOrderByIdDesc(stuId);
        if (app.isEmpty()) return null;
        return appMapper.toMap(app.get());
    }

    /**
     * The newest finished ID. It stays available after the physical card is reported lost or
     * damaged, so the student can still identify themselves while the replacement is made.
     */
    public Map<String, Object> getDigitalId(String stuId) {
        return appRepo.findByStudentIdOrderByIdDesc(stuId).stream()
                .filter(app -> List.of("completed", "claimed").contains(app.getStatus()))
                .findFirst()
                .map(appMapper::toMap)
                .orElse(null);
    }

    public Map<String, Object> submit(String studentId, String photoBase64, String corBase64, String libraryId) {
        if (studentId == null || photoBase64 == null || corBase64 == null || libraryId == null) {
            throw ApiException.badRequest("Missing required fields");
        }
        if (!photoBase64.matches("^data:image/(jpeg|png|jpg).*")) {
            throw ApiException.badRequest("ID Photo must be a JPG or PNG image.");
        }
        if (!corBase64.matches("^data:image/(jpeg|png|jpg).*")) {
            throw ApiException.badRequest("COR must be a JPG or PNG image.");
        }
        userRepo.findByStuId(studentId).orElseThrow(() -> ApiException.notFound("Student not found"));

        try {
            Path idImgDir = Paths.get(uploadDir, "id-applications").toAbsolutePath().normalize();
            Files.createDirectories(idImgDir);

            long timestamp = System.currentTimeMillis();
            String photoFilename = studentId + "_photo_" + timestamp + ".jpg";
            String corFilename = studentId + "_cor_" + timestamp + ".jpg";

            compressAndSave(photoBase64, idImgDir.resolve(photoFilename).toFile(), 800, 0.8f);
            compressAndSave(corBase64, idImgDir.resolve(corFilename).toFile(), 1200, 0.8f);

            Map<String, Object> saved = transaction.execute(status -> replaceActiveApplication(
                    studentId, "/uploads/id-applications/" + photoFilename,
                    "/uploads/id-applications/" + corFilename, libraryId));

            // Sent after the commit, so a dashboard that reloads right away finds the application
            notificationService.notifyAdmins("new_submission", Map.of("studentId", studentId));

            return saved;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to save ID application for student {}", studentId, e);
            throw new RuntimeException("Failed to save ID application", e);
        }
    }

    /** Files the new application and drops any unfinished one, so a student has only one in progress. */
    private Map<String, Object> replaceActiveApplication(String studentId, String photoPath,
                                                         String corPath, String libraryId) {
        userRepo.lockByStuId(studentId).orElseThrow(() -> ApiException.notFound("Student not found"));

        // Finished, rejected and lost entries stay in the ledger
        for (IdApplication existing : appRepo.findByStudentId(studentId)) {
            if (List.of("uploaded", "received", "processing").contains(existing.getStatus())) {
                appRepo.delete(existing);
            }
        }

        IdApplication app = new IdApplication();
        app.setStudentId(studentId);
        app.setStatus("uploaded");
        app.setPhotoPath(photoPath);
        app.setCorPath(corPath);
        app.setLibraryId(libraryId);
        appRepo.save(app);
        return appMapper.toMap(app);
    }

    private void compressAndSave(String base64Data, File output, int maxWidth, float quality) throws Exception {
        String raw = base64Data.replaceFirst("^data:.*?;base64,", "");
        byte[] imageBytes = Base64.getDecoder().decode(raw);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (image == null) throw new Exception("Could not read image data");
        int width = Math.min(image.getWidth(), maxWidth);
        Thumbnails.of(image).width(width).outputFormat("jpg").outputQuality(quality).toFile(output);
    }

    /** Requests a replacement for a claimed ID */
    public Map<String, Object> reportLost(String stuId, String reason) {
        transaction.executeWithoutResult(status -> fileLossReport(stuId, reason));

        // Notify admins of lost ID request
        notificationService.notifyAdmins("status_update", Map.of("studentId", stuId, "status", "lost_requested"));

        return Map.of("success", true, "message", "Replacement request submitted. Awaiting admin approval.");
    }

    private void fileLossReport(String stuId, String reason) {
        // Locked first, so a second report waits and then sees this one
        userRepo.lockByStuId(stuId);

        IdApplication latest = appRepo.findFirstByStudentIdOrderByIdDesc(stuId)
                .orElseThrow(() -> ApiException.notFound("No application found for this student."));
        // Allow reporting from 'claimed' or 'lost_declined' states
        String notReportable = "Only fully claimed IDs or declined requests can be reported as lost or damaged.";
        if (!List.of("claimed", "lost_declined").contains(latest.getStatus())) {
            throw ApiException.badRequest(notReportable);
        }

        IdApplication claim = "claimed".equals(latest.getStatus())
                ? latest
                : appRepo.findByStudentIdOrderByIdDesc(stuId).stream()
                        .filter(app -> "claimed".equals(app.getStatus()))
                        .findFirst()
                        .orElse(latest.getClaim());
        if (claim == null) {
            throw ApiException.badRequest(notReportable);
        }

        IdApplication request = new IdApplication();
        request.setStudentId(stuId);
        request.setStatus("lost_requested");
        request.setLostReason(reason);
        request.setUpdatedBy("student");
        request.setClaim(claim);
        appRepo.save(request);
    }
}
