INSERT INTO courses (course_code, college, course_name)
VALUES ('BSIT', 'COLLEGE OF SCIENCE', 'BS in Information Technology');

INSERT INTO subjects (id, subject_code, description)
VALUES (1, 'OLD 101', 'First Subject'), (2, 'OLD 102', 'Second Subject');

INSERT INTO users (id, stu_id, first_name, last_name, course, year_level, section, birthday, username)
VALUES (1, '880001', 'Plain', 'Student', 'BSIT', '3', 'E', '2004-05-12', 'legacy_one'),
       (2, '880002', 'Worded', 'Student', 'BSIT', '3rd Year', 'E', '2000-11-21', NULL),
       (3, '880003', 'Blank', 'Student', '', '', NULL, '', NULL);

INSERT INTO student_grades (id, stu_id, subject_id, grade, semester, academic_year, year_level)
VALUES (1, '880001', 1, '1.25', '1st Semester', '2025-2026', 3),
       (2, '880001', 2, 'INC', '1st Semester', '2025-2026', 3);

-- Loss reports used to hold a copy of the claimed card's files and library number.
INSERT INTO id_applications (id, student_id, status, photo_path, cor_path, library_id, lost_reason)
VALUES (1, '880001', 'claimed', '/uploads/id-applications/a_photo.jpg', '/uploads/id-applications/a_cor.jpg', 'LIB-1', NULL),
       (2, '880001', 'lost', '/uploads/id-applications/a_photo.jpg', '/uploads/id-applications/a_cor.jpg', 'LIB-1', 'left it on the bus'),
       (3, '880001', 'claimed', '/uploads/id-applications/b_photo.jpg', '/uploads/id-applications/b_cor.jpg', 'LIB-2', NULL),
       (4, '880002', 'claimed', '/uploads/id-applications/c_photo.jpg', '/uploads/id-applications/c_cor.jpg', NULL, NULL),
       (5, '880002', 'lost_declined', '/uploads/id-applications/c_photo.jpg', '/uploads/id-applications/c_cor.jpg', NULL, 'maybe lost'),
       (6, '880002', 'lost_requested', '/uploads/id-applications/c_photo.jpg', '/uploads/id-applications/c_cor.jpg', NULL, 'really lost'),
       (7, '880003', 'lost', '/uploads/id-applications/d_photo.jpg', '/uploads/id-applications/d_cor.jpg', 'LIB-4', 'no claim on record');

INSERT INTO fb_posts (id, fb_post_id, department, dept_label, post_text, post_date)
VALUES (1, 'p1', 'cs', 'College of Science', 'utc', '2026-11-30T04:15:00Z'),
       (2, 'p2', 'usc', 'University Student Council', 'fraction', '2026-11-29T10:00:00.500Z'),
       (3, 'p3', 'cba', 'College of Business Administration', 'no zone', '2026-11-28T09:30:00'),
       (4, 'p4', 'cs', 'College of Science', 'undated', NULL);

INSERT INTO audit_log (id, action, actor, role, target, details, created_at)
VALUES (1, 'STATUS', 'admin', 'ADMIN', 'student:880001', NULL, '2026-01-01 00:00:00');
