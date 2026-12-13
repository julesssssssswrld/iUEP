# Faculty Student Records Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Group the faculty student page by where students use each detail, save a term's grades together, and protect a registered student's email.

**Architecture:** The BSIT curriculum moves to `com.iuep.service.Curriculum`, read by the seeder and two new faculty endpoints. The pages stay plain HTML/JS using `style.css`.

**Tech Stack:** Java 21, Spring Boot 3.5.0, JUnit 5, MockMvc, plain JavaScript.

**Spec:** `docs/superpowers/specs/2026-12-13-faculty-student-records-design.md`

## Global Constraints

- Branch `feat/faculty-student-records`. No Claude credit in any commit.
- Profile groups and fields: "Sign-up" (Student ID, Birthday), "University ID" (Name as printed, Course, College, Year & Section), "Portal account" (Email, Status).
- Buttons: "Add Term Grades", "Save grades", "Add Grade". School year starts in June.
- UI work follows `ui-ux-pro-max:ui-ux-pro-max`: a label on every select, errors beside the form, existing styles.
- Backend tests (containers and MariaDB running):

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*DB_[A-Z_]+=' } | ForEach-Object { $k,$v = $_ -split '=',2; [Environment]::SetEnvironmentVariable($k.Trim(),$v) }
cd backend; .\mvnw.cmd test "-Dtest=FacultyAccessTests"; cd ..
```

## Review Focus

- A term already recorded under another academic year: the sheet fills in that year and its grades.
- A student outside BSIT: no "Add Term Grades" button, "Add Grade" still works.
- A failed term save: the sheet stays open with the choices kept and the error shown.
- Editing a registered student without touching the email: saves.
- Changing year level or semester in the sheet: the subject list and filled grades follow.

---

### Task 1: Term endpoints and email lock

**Files:**
- Create: `backend/src/main/java/com/iuep/service/Curriculum.java`
- Modify: `seed/DataSeeder.java`, `service/FacultyService.java`, `controller/FacultyController.java`
- Test: `backend/src/test/java/com/iuep/FacultyAccessTests.java`

**Interfaces:**
- Produces: `static List<String> Curriculum.bsit(int yearLevel, String semester)`
- Produces: `GET /api/faculty/students/{stuId}/curriculum?yearLevel=&semester=` returns `[{subjectCode, description}]`, empty outside BSIT
- Produces: `PUT /api/faculty/students/{stuId}/grades/term`, body `{yearLevel, semester, academicYear, grades:[{subjectCode, grade}]}`, returns `{created, updated}`

- [ ] **Step 1: Write failing tests:** `curriculumListsTermSubjectsForBsitOnly`, `termGradesAreSavedTogether`, `termSaveWithABadRowSavesNothing`, `termAboveTheStudentsYearIsRejected`, `registeredStudentsEmailCannotBeReplaced`
- [ ] **Step 2: Run them; expect failures (no such endpoints, email overwritten)**
- [ ] **Step 3: Implement** `FacultyService.listCurriculum(String stuId, int yearLevel, String semester)`, `saveTermGrades(String stuId, Map<String, ?> body)` (validate every row before writing, `@Transactional`, one `SAVE_TERM_GRADES` audit entry) and the email check in `updateStudent` (registered: blank keeps the address, a different one is 400)
- [ ] **Step 4: Run all of `FacultyAccessTests`; expect pass**
- [ ] **Step 5: Commit**

### Task 2: Profile groups

**Files:**
- Modify: `static/faculty-student.html`, `static/faculty-student.js`, `static/faculty-students.js`

- [ ] **Step 1: Replace the profile list with the three groups; College from `Staff.loadCourses()`; "Name as printed" is first name, middle initial, last name in capitals**
- [ ] **Step 2: Disable `#f-email` in Edit Student when `student.registered`**
- [ ] **Step 3: Check in the browser, then commit**

### Task 3: Term grade sheet

**Files:**
- Modify: `static/faculty-student.html`, `static/faculty-student.js`, `static/style.css`

**Interfaces:**
- Consumes: both endpoints from Task 1

- [ ] **Step 1: Add the "Add Term Grades" button (BSIT only) and popover: year level up to the student's, semester, academic year, one row per subject**
- [ ] **Step 2: Fill recorded grades with no blank choice; send only chosen grades to the term endpoint**
- [ ] **Step 3: Check each Review Focus line in the browser with a temporary student, then delete it**
- [ ] **Step 4: Run the full backend tests and commit**
