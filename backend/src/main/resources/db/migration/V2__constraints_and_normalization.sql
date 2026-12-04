-- Gives every column a proper type, stores each fact once and lets the database enforce the rules.
-- CheckedMigration has already rejected any row that would not fit.

-- Students
UPDATE users SET course = NULL WHERE TRIM(course) = '';
UPDATE users SET username = NULL WHERE TRIM(username) = '';
UPDATE users SET birthday = NULL WHERE TRIM(birthday) = '';
UPDATE users SET year_level = NULL WHERE TRIM(year_level) = '';
-- "3rd Year" and "3" both become 3.
UPDATE users SET year_level = SUBSTRING(TRIM(year_level), 1, 1) WHERE year_level IS NOT NULL;

ALTER TABLE users
    MODIFY birthday DATE DEFAULT NULL,
    MODIFY year_level INT DEFAULT NULL;

ALTER TABLE users
    ADD CONSTRAINT uk_users_username UNIQUE (username),
    ADD CONSTRAINT fk_users_course FOREIGN KEY (course) REFERENCES courses (course_code),
    ADD CONSTRAINT ck_users_year_level CHECK (year_level BETWEEN 1 AND 5);

-- Grades
ALTER TABLE student_grades
    ADD CONSTRAINT fk_student_grades_student FOREIGN KEY (stu_id) REFERENCES users (stu_id),
    ADD CONSTRAINT uk_student_grades_term UNIQUE (stu_id, subject_id, semester, academic_year),
    ADD CONSTRAINT ck_student_grades_grade CHECK (grade IN
        ('1.00', '1.25', '1.50', '1.75', '2.00', '2.25', '2.50', '2.75', '3.00', '5.00', 'INC', 'DRP')),
    ADD CONSTRAINT ck_student_grades_semester CHECK (semester IN ('1st Semester', '2nd Semester')),
    ADD CONSTRAINT ck_student_grades_year_level CHECK (year_level BETWEEN 1 AND 5);

-- ID applications: a loss report points at the claimed card instead of copying its details.
ALTER TABLE id_applications ADD claim_id BIGINT DEFAULT NULL;

UPDATE id_applications report
    JOIN (SELECT l.id AS report_id, MAX(c.id) AS claim_id
          FROM id_applications l
                   JOIN id_applications c
                        ON c.student_id = l.student_id AND c.status = 'claimed' AND c.id < l.id
          WHERE l.status IN ('lost_requested', 'lost', 'lost_declined')
          GROUP BY l.id) found ON found.report_id = report.id
SET report.claim_id = found.claim_id;

UPDATE id_applications report
    JOIN id_applications claim ON claim.id = report.claim_id
SET report.photo_path = NULLIF(report.photo_path, claim.photo_path),
    report.cor_path   = NULLIF(report.cor_path, claim.cor_path),
    report.library_id = NULLIF(report.library_id, claim.library_id);

ALTER TABLE id_applications
    DROP COLUMN photo_base64,
    DROP COLUMN cor_base64;

ALTER TABLE id_applications
    ADD CONSTRAINT fk_id_applications_student FOREIGN KEY (student_id) REFERENCES users (stu_id),
    ADD CONSTRAINT fk_id_applications_claim FOREIGN KEY (claim_id) REFERENCES id_applications (id)
        ON DELETE SET NULL,
    ADD CONSTRAINT ck_id_applications_status CHECK (status IN
        ('uploaded', 'received', 'processing', 'completed', 'claimed', 'rejected',
         'lost_requested', 'lost', 'lost_declined'));

-- Posts: dates are UTC, and the department name follows from the department code.
UPDATE fb_posts SET post_date = NULL WHERE TRIM(post_date) = '';
UPDATE fb_posts SET post_date = REPLACE(REPLACE(post_date, 'T', ' '), 'Z', '');

ALTER TABLE fb_posts
    MODIFY post_date DATETIME(6) DEFAULT NULL,
    DROP COLUMN dept_label;

-- Columns the application searches by
CREATE INDEX ix_fb_posts_department ON fb_posts (department);
CREATE INDEX ix_otp_codes_email_purpose ON otp_codes (email, purpose);
CREATE INDEX ix_audit_log_target ON audit_log (target);
