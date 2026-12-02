export const archiveYear = "2026";

// 활동 ID별 날짜를 YYYY-MM-DD 형식으로 입력하세요.
export const archiveActivityDates = {};

export const archivedActivities = [].map(
  ([key, title, photos = [`activity-${key}.jpg`]]) => ({
    id: `archive-${key}`,
    title,
    imageUrls: photos.map((filename) => `../img/${filename}`),
  }),
);
