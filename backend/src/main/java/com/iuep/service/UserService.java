package com.iuep.service;

import com.iuep.entity.User;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final ImageStorage images;
    private final UploadCleanupService uploadCleanup;

    public UserService(UserRepository userRepo, PasswordEncoder passwordEncoder,
                       ImageStorage images, UploadCleanupService uploadCleanup) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.images = images;
        this.uploadCleanup = uploadCleanup;
    }

    public User getUser(String stuId) {
        return userRepo.findByStuId(stuId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    /**
     * Replaces the profile picture: {@code image} is a new picture as a data URL, or null/blank
     * to remove the current one. The picture goes to the uploads folder; the database gets its link.
     */
    public Map<String, Object> updateProfilePic(String stuId, String image) {
        User user = getUser(stuId);
        String previous = user.getProfilePic();
        // File names are random because /uploads is readable by anyone who knows the link.
        String link = image == null || image.isBlank() ? null
                : images.save(image, ImageStorage.Upload.PROFILE_PICTURE, UUID.randomUUID() + ".jpg");
        user.setProfilePic(link);
        try {
            userRepo.save(user);
        } catch (RuntimeException e) {
            if (link != null) uploadCleanup.deleteUploads(List.of(link));
            throw e;
        }
        // Only after the new link is saved, so the database never points at a deleted file.
        if (previous != null) uploadCleanup.deleteUploads(List.of(previous));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("profile_pic", link);
        return result;
    }

    public Map<String, Object> updateUsername(String stuId, String username) {
        if (username == null || username.trim().length() < 3) {
            throw ApiException.badRequest("Username must be at least 3 characters.");
        }

        User user = getUser(stuId);
        var existing = userRepo.findByUsernameAndStuIdNot(username.trim(), stuId);
        if (existing.isPresent()) {
            throw ApiException.conflict("Username already taken.");
        }

        user.setUsername(username.trim());
        userRepo.save(user);
        return Map.of("success", true);
    }

    public Map<String, Object> updatePassword(String stuId, String currentPassword, String newPassword) {
        if (currentPassword == null) {
            throw ApiException.badRequest("Current password is required.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw ApiException.badRequest("New password must be at least 8 characters.");
        }

        User user = getUser(stuId);

        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.unauthorized("Current password is incorrect.");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepo.save(user);
        return Map.of("success", true);
    }
}
