-- The tables as Hibernate created them before migrations. "IF NOT EXISTS" leaves existing
-- databases alone and only adds a table that is missing.

CREATE TABLE IF NOT EXISTS admins (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    created_at    DATETIME(6)  DEFAULT NULL,
    display_name  VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) DEFAULT NULL,
    role          VARCHAR(255) DEFAULT NULL,
    username      VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UKmi8vkhus4xbdbqcac2jm4spvd (username)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS audit_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    action     VARCHAR(255) NOT NULL,
    actor      VARCHAR(255) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    details    TEXT         DEFAULT NULL,
    role       VARCHAR(255) NOT NULL,
    target     VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS courses (
    course_code VARCHAR(255) NOT NULL,
    college     VARCHAR(255) NOT NULL,
    course_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (course_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS faculty (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    created_at    DATETIME(6)  DEFAULT NULL,
    department    VARCHAR(255) DEFAULT NULL,
    email         VARCHAR(255) DEFAULT NULL,
    first_name    VARCHAR(255) NOT NULL,
    last_name     VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    username      VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UKgs88nm8eftfadm7i9kiwa4qpe (username)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS fb_posts (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    comments   INT          DEFAULT NULL,
    department VARCHAR(255) NOT NULL,
    dept_label VARCHAR(255) NOT NULL,
    fb_post_id VARCHAR(255) NOT NULL,
    image_url  TEXT         DEFAULT NULL,
    likes      INT          DEFAULT NULL,
    page_name  TEXT         DEFAULT NULL,
    post_date  VARCHAR(255) DEFAULT NULL,
    post_text  MEDIUMTEXT   DEFAULT NULL,
    post_url   TEXT         DEFAULT NULL,
    scraped_at DATETIME(6)  DEFAULT NULL,
    shares     INT          DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UKo00ywd55b07ibo8ed20fhodan (fb_post_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS id_applications (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    cor_base64       LONGTEXT     DEFAULT NULL,
    cor_path         VARCHAR(255) DEFAULT NULL,
    library_id       VARCHAR(255) DEFAULT NULL,
    lost_reason      TEXT         DEFAULT NULL,
    photo_base64     LONGTEXT     DEFAULT NULL,
    photo_path       VARCHAR(255) DEFAULT NULL,
    rejection_reason TEXT         DEFAULT NULL,
    status           VARCHAR(255) NOT NULL,
    student_id       VARCHAR(255) NOT NULL,
    submitted_at     DATETIME(6)  DEFAULT NULL,
    updated_at       DATETIME(6)  DEFAULT NULL,
    updated_by       VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS otp_codes (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    code       VARCHAR(255) NOT NULL,
    created_at DATETIME(6)  DEFAULT NULL,
    email      VARCHAR(255) NOT NULL,
    expires_at DATETIME(6)  NOT NULL,
    purpose    VARCHAR(255) NOT NULL,
    verified   BIT(1)       DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS scrape_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    department VARCHAR(255) NOT NULL,
    post_count INT          DEFAULT NULL,
    scraped_at DATETIME(6)  DEFAULT NULL,
    status     VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS subjects (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    description  VARCHAR(255) NOT NULL,
    subject_code VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UKqt734ivq9gq4yo4p1j1lhhk8l (subject_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS student_grades (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    academic_year VARCHAR(255) NOT NULL,
    grade         VARCHAR(255) NOT NULL,
    semester      VARCHAR(255) NOT NULL,
    stu_id        VARCHAR(255) NOT NULL,
    year_level    INT          NOT NULL,
    subject_id    BIGINT       NOT NULL,
    PRIMARY KEY (id),
    KEY FK2prq6208b200k5vwbupe5p5wx (subject_id),
    CONSTRAINT FK2prq6208b200k5vwbupe5p5wx FOREIGN KEY (subject_id) REFERENCES subjects (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    birthday      VARCHAR(255) DEFAULT NULL,
    course        VARCHAR(255) DEFAULT NULL,
    created_at    DATETIME(6)  DEFAULT NULL,
    email         VARCHAR(255) DEFAULT NULL,
    first_name    VARCHAR(255) NOT NULL,
    last_name     VARCHAR(255) NOT NULL,
    middle_name   VARCHAR(255) DEFAULT NULL,
    password_hash VARCHAR(255) DEFAULT NULL,
    profile_pic   LONGTEXT     DEFAULT NULL,
    section       VARCHAR(255) DEFAULT NULL,
    stu_id        VARCHAR(255) NOT NULL,
    username      VARCHAR(255) DEFAULT NULL,
    year_level    VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY UKqmwmvv6un4msjovw3xord66uv (stu_id)
) ENGINE=InnoDB;
