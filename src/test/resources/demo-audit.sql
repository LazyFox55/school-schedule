WITH
class_order AS (
    SELECT id, code, (row_number() OVER (ORDER BY id) - 1)::int AS idx FROM school_classes
),
teacher_order AS (
    SELECT id, (row_number() OVER (ORDER BY id) - 1)::int AS idx FROM teachers
),
subject_order AS (
    SELECT id, (row_number() OVER (ORDER BY id) - 1)::int AS idx FROM subjects
),
room_order AS (
    SELECT id, code, (row_number() OVER (ORDER BY id) - 1)::int AS idx FROM classrooms
),
slots AS (
    SELECT weekday, lesson_number, (weekday - 1) * 6 + lesson_number - 1 AS idx
    FROM generate_series(1, 5) AS d(weekday) CROSS JOIN lesson_slots
),
base AS (
    SELECT s.weekday, s.lesson_number, c.id AS class_id,
        CASE WHEN s.idx = 11 AND c.idx IN (12, 14, 16) THEN 1 END AS subgroup_number,
        p.id AS subject_id, t.id AS teacher_id, r.id AS classroom_id
    FROM slots s
    CROSS JOIN class_order c
    JOIN teacher_order t ON t.idx = (c.idx + s.idx) % 25
    JOIN subject_order p ON p.idx = t.idx % 18
    JOIN room_order r ON r.idx = c.idx
    WHERE NOT (s.idx = 29 AND c.idx = 16)
),
free_teachers AS (
    SELECT t.*, row_number() OVER (ORDER BY t.idx) - 1 AS position
    FROM teacher_order t WHERE NOT EXISTS (
        SELECT 1 FROM base b WHERE b.weekday = 2 AND b.lesson_number = 6 AND b.teacher_id = t.id
    )
),
expected AS (
    SELECT * FROM base
    UNION ALL
    SELECT 2, 6, c.id, 2, p.id, t.id, r.id
    FROM class_order c
    JOIN free_teachers t ON t.position = (c.idx - 12) / 2
    JOIN subject_order p ON p.idx = t.idx % 18
    JOIN room_order r ON r.idx = 22 + t.position
    WHERE c.idx IN (12, 14, 16)
),
actual AS (
    SELECT weekday, lesson_slot_number, class_id, subgroup_number, subject_id, teacher_id, classroom_id
    FROM lessons
),
wrong_lessons AS (
    (SELECT * FROM expected EXCEPT ALL SELECT * FROM actual)
    UNION ALL
    (SELECT * FROM actual EXCEPT ALL SELECT * FROM expected)
),
conflicts AS (
    SELECT 1
    FROM lessons a
    JOIN lessons b ON a.id < b.id AND a.weekday = b.weekday
        AND a.lesson_slot_number = b.lesson_slot_number
    WHERE a.teacher_id = b.teacher_id OR a.classroom_id = b.classroom_id
        OR (a.class_id = b.class_id AND (
            a.subgroup_number IS NULL OR b.subgroup_number IS NULL
            OR a.subgroup_number = b.subgroup_number
        ))
),
distribution AS (
    SELECT c.code, count(s.id) AS pupils, count(*) FILTER (WHERE s.subgroup_number = 1) AS sub1,
        count(*) FILTER (WHERE s.subgroup_number = 2) AS sub2
    FROM school_classes c LEFT JOIN students s ON s.class_id = c.id
    GROUP BY c.id
),
visibility AS (
    SELECT s.id, c.code, t.idx, count(l.id) AS visible
    FROM students s JOIN school_classes c ON c.id = s.class_id
    CROSS JOIN slots t
    LEFT JOIN lessons l ON l.class_id = s.class_id AND l.weekday = t.weekday
        AND l.lesson_slot_number = t.lesson_number
        AND (l.subgroup_number IS NULL OR l.subgroup_number = s.subgroup_number)
    GROUP BY s.id, c.code, t.idx
),
options AS (
    SELECT s.weekday, s.lesson_number, r.code
    FROM slots s CROSS JOIN room_order r
    CROSS JOIN class_order c CROSS JOIN teacher_order t
    WHERE c.code = '9А' AND t.idx = 20 AND NOT EXISTS (
        SELECT 1 FROM lessons l WHERE l.weekday = s.weekday
            AND l.lesson_slot_number = s.lesson_number
            AND (l.class_id = c.id OR l.teacher_id = t.id OR l.classroom_id = r.id)
    )
)
SELECT
    (SELECT count(*) FROM school_classes) AS classes,
    (SELECT count(*) FROM students) AS students,
    (SELECT count(*) FROM teachers) AS teachers,
    (SELECT count(*) FROM subjects) AS subjects,
    (SELECT count(*) FROM classrooms) AS classrooms,
    (SELECT count(*) FROM subgroups) AS subgroups,
    (SELECT count(DISTINCT class_id) FROM subgroups) AS split_classes,
    (SELECT string_agg(DISTINCT c.code, ',' ORDER BY c.code)
       FROM subgroups g JOIN school_classes c ON c.id = g.class_id) AS split_codes,
    (SELECT count(*) FROM users) AS users,
    (SELECT count(*) FROM users WHERE status = 'PENDING' AND role IS NULL
        AND student_id IS NULL AND teacher_id IS NULL) AS pending,
    (SELECT count(*) FROM users WHERE status = 'ACTIVE' AND role = 'ADMIN') AS admins,
    (SELECT count(*) FROM users WHERE status = 'ACTIVE' AND role = 'TEACHER'
        AND teacher_id IS NOT NULL) AS teacher_accounts,
    (SELECT count(*) FROM users WHERE status = 'ACTIVE' AND role = 'STUDENT'
        AND student_id IS NOT NULL) AS student_accounts,
    (SELECT count(*) FROM lesson_slots) AS lesson_slots,
    (SELECT count(*) FROM lessons) AS lessons,
    (SELECT count(*) FROM lessons WHERE subgroup_number IS NOT NULL) AS subgroup_lessons,
    (SELECT count(*) FROM wrong_lessons) AS wrong_lessons,
    (SELECT count(*) FROM conflicts) AS conflicts,
    (SELECT count(*) FROM distribution WHERE pupils <> 20
        OR (code IN ('7А', '8А', '9А') AND (sub1 <> 10 OR sub2 <> 10))
        OR (code NOT IN ('7А', '8А', '9А') AND (sub1 <> 0 OR sub2 <> 0))) AS wrong_distribution,
    (SELECT count(*) FROM visibility) AS visibility_checks,
    (SELECT sum(visible) FROM visibility) AS visible_lessons,
    (SELECT count(*) FROM visibility WHERE visible <>
        CASE WHEN code = '9А' AND idx = 29 THEN 0 ELSE 1 END) AS wrong_visibility,
    (SELECT count(*) FROM options) AS options,
    (SELECT count(*) FROM options WHERE weekday <> 5 OR lesson_number <> 6) AS wrong_options,
    (SELECT string_agg(code, ',' ORDER BY code) FROM options) AS option_rooms;
