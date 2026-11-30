INSERT INTO activity_image (activity_id, image_url, sort_order)
SELECT a.id, a.image_url, 1
FROM activity a
WHERE a.image_url IS NOT NULL
  AND TRIM(a.image_url) <> ''
  AND NOT EXISTS (
      SELECT 1
      FROM activity_image i
      WHERE i.activity_id = a.id
  );
