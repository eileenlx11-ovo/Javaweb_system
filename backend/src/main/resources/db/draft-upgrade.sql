-- 正式选课优先。旧版允许把多个平行班同时放入预选，按最近保存时间保留一个。
-- 只更改重复项的 in_plan，收藏、余量提醒、原始时间以及所有正式选课记录原样保留。
UPDATE favorites f SET in_plan = FALSE
WHERE f.in_plan AND EXISTS (
    SELECT 1 FROM courses t
    WHERE t.id = f.course_id AND (
        EXISTS (
            SELECT 1 FROM enrollments e JOIN courses o ON o.id = e.course_id
            WHERE e.student_id = f.student_id AND o.term_id = t.term_id
              AND (o.id = t.id OR (t.course_group <> '' AND t.course_group = o.course_group))
        ) OR (t.course_group <> '' AND EXISTS (
            SELECT 1 FROM favorites n JOIN courses o ON o.id = n.course_id
            WHERE n.student_id = f.student_id AND n.in_plan AND o.term_id = t.term_id
              AND t.course_group = o.course_group
              AND (n.created_at > f.created_at OR (n.created_at = f.created_at AND n.course_id < f.course_id))
        ))
    )
);

