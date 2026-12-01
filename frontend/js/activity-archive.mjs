export const archiveYear = "2026";

// 활동 ID별 날짜를 YYYY-MM-DD 형식으로 입력하세요.
export const archiveActivityDates = {
  "archive-freshman-welcome": "2026-02-26", // 신입생 환영회
  "archive-spring-opening": "2026-03-12",   // 1학기 개강총회
  "archive-python-seminar": "2026-03-30",   // 파이썬 세미나
  "archive-github-seminar": "2026-04-03",   // 깃허브 세미나
  "archive-retreat": "2026-05-09",         // MT
  "archive-teachers-day": "2026-05-15",    // 스승의 날
  "archive-server-seminar": "2026-05-27",  // 서버 세미나
  "archive-spring-closing": "2026-05-28",   // 1학기 종강총회
  "archive-exam-snacks": "2026-06-09",      // 기말고사 간식사업
  "archive-fall-opening": "2026-09-08",    // 2학기 개강총회
  "archive-project": "2026-10-13",         // 배짱이 프로젝트
  "archive-esports": "2026-10-23",         // e 스포츠
  "archive-fall-closing": "2026-11-26",    // 2학기 종강총회
};

export const archivedActivities = [
  ["freshman-welcome", "신입생 환영회"],
  ["spring-opening", "1학기 개강총회"],
  ["python-seminar", "파이썬 세미나"],
  ["github-seminar", "깃허브 세미나"],
  ["retreat", "MT"],
  ["teachers-day", "스승의 날"],
  ["exam-snacks", "기말고사 간식사업"],
  [
    "spring-closing",
    "1학기 종강총회",
    ["activity-spring-closing-1.jpg", "activity-spring-closing.jpg"],
  ],
  ["fall-opening", "2학기 개강총회"],
  ["esports", "e 스포츠"],
  ["project", "배짱이 프로젝트"],
  ["server-seminar", "서버 세미나"],
  ["fall-closing", "2학기 종강총회"],
].map(([key, title, photos = [`activity-${key}.jpg`]]) => ({
  id: `archive-${key}`,
  title,
  imageUrls: photos.map((filename) => `../img/${filename}`),
}));
