# Faculty page: match what students use

## Intent

The faculty page stands in for the university's server in the demo. It should show where each thing on the student side comes from, and entering it should follow a sensible process.

## Goals

- The student page groups record details by where the student uses them.
- Grades for a term are entered and saved together.
- The faculty side cannot replace the email a registered student verified.

## Non-goals

- Section-wide grade entry.
- Curriculum lists for courses other than BSIT.
- Changes to the student list or the import page.

## Anti-goals

- A save that stores some of a term's grades and drops the rest.
- A blank choice that silently keeps an old grade.

## Constraints

- Demo-only page: no further than what the demo needs.
- Existing styles and wording; new wording is limited to what is listed here.

## Approaches

| Approach | Trade-off |
| :--- | :--- |
| **Per student, one term at a time** (chosen) | Matches a student's record. Encoding a whole section means opening each student |
| Per subject for a whole section | How a professor grades, but not what a university record server shows |
| Only filter the subject list and relabel | Least work, but grades are still entered one at a time |

## Design

### Profile

One card, three groups:

| Group | Fields |
| :--- | :--- |
| Sign-up | Student ID, Birthday |
| University ID | Name as printed, Course, College, Year & Section |
| Portal account | Email, Status |

"Name as printed" is written as on the ID card: `JULES IAN C. TOMACAS`.

### Term grades

- **Add Term Grades** asks for year level (up to the student's current one) and semester. The academic year fills in: the one already recorded for that term, otherwise counted back from the current school year, which starts in June.
- The BSIT curriculum subjects for that term are listed, each with a grade choice.
- Recorded grades are filled in and have no blank choice. Blank subjects are not saved.
- One **Save grades** button. The server saves all of them or none.
- **Add Grade**, edit and delete stay for single grades.
- Students in other courses see only **Add Grade**.

The curriculum moves from the seeder to its own class so the seeder and the faculty API read the same list.

### Email

Once a student has an account, the Email field in Edit Student is disabled and the server refuses a different address.
