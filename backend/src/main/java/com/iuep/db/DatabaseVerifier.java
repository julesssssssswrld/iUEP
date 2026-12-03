package com.iuep.db;

import com.iuep.repository.AdminRepository;
import com.iuep.repository.CourseRepository;
import com.iuep.repository.SubjectRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Last startup step, after seeding: makes sure the reference data the portal cannot work
 * without is present. Throwing here aborts startup.
 */
@Component
@Order(2)
public class DatabaseVerifier implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseVerifier.class);

    private final AdminRepository adminRepo;
    private final CourseRepository courseRepo;
    private final SubjectRepository subjectRepo;

    public DatabaseVerifier(AdminRepository adminRepo, CourseRepository courseRepo, SubjectRepository subjectRepo) {
        this.adminRepo = adminRepo;
        this.courseRepo = courseRepo;
        this.subjectRepo = subjectRepo;
    }

    @Override
    public void run(String... args) {
        List<String> missing = new ArrayList<>();
        if (adminRepo.count() == 0) missing.add("admin account");
        if (courseRepo.count() == 0) missing.add("courses");
        if (subjectRepo.count() == 0) missing.add("subjects");
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Database is not initialised properly; missing: " + String.join(", ", missing));
        }
        log.info("[DB] Database verified.");
    }
}
