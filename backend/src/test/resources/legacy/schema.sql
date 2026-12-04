-- The schema Hibernate created before migrations were introduced. Used to test upgrading.
CREATE TABLE `admins` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `display_name` varchar(255) NOT NULL,
  `password_hash` varchar(255) DEFAULT NULL,
  `role` varchar(255) DEFAULT NULL,
  `username` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKmi8vkhus4xbdbqcac2jm4spvd` (`username`)
) ENGINE=InnoDB;

CREATE TABLE `audit_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `action` varchar(255) NOT NULL,
  `actor` varchar(255) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `details` text DEFAULT NULL,
  `role` varchar(255) NOT NULL,
  `target` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB;

CREATE TABLE `courses` (
  `course_code` varchar(255) NOT NULL,
  `college` varchar(255) NOT NULL,
  `course_name` varchar(255) NOT NULL,
  PRIMARY KEY (`course_code`)
) ENGINE=InnoDB;

CREATE TABLE `faculty` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `department` varchar(255) DEFAULT NULL,
  `email` varchar(255) DEFAULT NULL,
  `first_name` varchar(255) NOT NULL,
  `last_name` varchar(255) NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  `username` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKgs88nm8eftfadm7i9kiwa4qpe` (`username`)
) ENGINE=InnoDB;

CREATE TABLE `fb_posts` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `comments` int(11) DEFAULT NULL,
  `department` varchar(255) NOT NULL,
  `dept_label` varchar(255) NOT NULL,
  `fb_post_id` varchar(255) NOT NULL,
  `image_url` text DEFAULT NULL,
  `likes` int(11) DEFAULT NULL,
  `page_name` text DEFAULT NULL,
  `post_date` varchar(255) DEFAULT NULL,
  `post_text` mediumtext DEFAULT NULL,
  `post_url` text DEFAULT NULL,
  `scraped_at` datetime(6) DEFAULT NULL,
  `shares` int(11) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKo00ywd55b07ibo8ed20fhodan` (`fb_post_id`)
) ENGINE=InnoDB;

CREATE TABLE `id_applications` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cor_base64` longtext DEFAULT NULL,
  `cor_path` varchar(255) DEFAULT NULL,
  `library_id` varchar(255) DEFAULT NULL,
  `lost_reason` text DEFAULT NULL,
  `photo_base64` longtext DEFAULT NULL,
  `photo_path` varchar(255) DEFAULT NULL,
  `rejection_reason` text DEFAULT NULL,
  `status` varchar(255) NOT NULL,
  `student_id` varchar(255) NOT NULL,
  `submitted_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `updated_by` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB;

CREATE TABLE `otp_codes` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `code` varchar(255) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `email` varchar(255) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `purpose` varchar(255) NOT NULL,
  `verified` bit(1) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB;

CREATE TABLE `scrape_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `department` varchar(255) NOT NULL,
  `post_count` int(11) DEFAULT NULL,
  `scraped_at` datetime(6) DEFAULT NULL,
  `status` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB;

CREATE TABLE `subjects` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `description` varchar(255) NOT NULL,
  `subject_code` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKqt734ivq9gq4yo4p1j1lhhk8l` (`subject_code`)
) ENGINE=InnoDB;

CREATE TABLE `student_grades` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `academic_year` varchar(255) NOT NULL,
  `grade` varchar(255) NOT NULL,
  `semester` varchar(255) NOT NULL,
  `stu_id` varchar(255) NOT NULL,
  `year_level` int(11) NOT NULL,
  `subject_id` bigint(20) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK2prq6208b200k5vwbupe5p5wx` (`subject_id`),
  CONSTRAINT `FK2prq6208b200k5vwbupe5p5wx` FOREIGN KEY (`subject_id`) REFERENCES `subjects` (`id`)
) ENGINE=InnoDB;

CREATE TABLE `users` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `birthday` varchar(255) DEFAULT NULL,
  `course` varchar(255) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `email` varchar(255) DEFAULT NULL,
  `first_name` varchar(255) NOT NULL,
  `last_name` varchar(255) NOT NULL,
  `middle_name` varchar(255) DEFAULT NULL,
  `password_hash` varchar(255) DEFAULT NULL,
  `profile_pic` longtext DEFAULT NULL,
  `section` varchar(255) DEFAULT NULL,
  `stu_id` varchar(255) NOT NULL,
  `username` varchar(255) DEFAULT NULL,
  `year_level` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKqmwmvv6un4msjovw3xord66uv` (`stu_id`)
) ENGINE=InnoDB;
