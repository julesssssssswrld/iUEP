INSERT INTO courses (course_code, college, course_name)
VALUES ('BSIT', 'COLLEGE OF SCIENCE', 'BS in Information Technology');

INSERT INTO subjects (id, subject_code, description) VALUES (1, 'OLD 101', 'First Subject');

INSERT INTO users (id, stu_id, first_name, last_name, course, year_level, birthday, username)
VALUES (1, '881001', 'Unknown', 'Course', 'NOPE', '3', '2004-05-12', 'twin_name'),
       (2, '881002', 'Odd', 'Values', 'BSIT', 'senior', '2004-02-30', 'twin_name');

-- 999999 matches no student.
INSERT INTO student_grades (id, stu_id, subject_id, grade, semester, academic_year, year_level)
VALUES (1, '999999', 1, '1.00', '1st Semester', '2025-2026', 1),
       (2, '881001', 1, '1.00', '1st Semester', '2025-2026', 1),
       (3, '881001', 1, '2.00', '1st Semester', '2025-2026', 1),
       (4, '881002', 1, '4.00', 'Summer', '2025-2026', 9);

INSERT INTO id_applications (id, student_id, status, photo_base64)
VALUES (1, '999999', 'uploaded', NULL),
       (2, '881001', 'ready', NULL),
       (3, '881002', 'uploaded', 'data:image/png;base64,AAAA');

INSERT INTO fb_posts (id, fb_post_id, department, dept_label, post_date)
VALUES (1, 'p1', 'cs', 'College of Science', 'yesterday');
