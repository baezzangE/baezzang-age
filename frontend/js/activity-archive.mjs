export const archiveYear = "2026";

// 활동 ID별 날짜를 YYYY-MM-DD 형식으로 입력하세요.
export const archiveActivityDates = {
  // "archive-project": "2026-11-10",
};

export const freshmanWelcomeActivity = {
  id: "archive-freshman-welcome",
  title: "신입생 환영회",
  imageUrls: ["../img/activity-freshman-welcome.jpg"],
};

export const archivedActivities = [
  freshmanWelcomeActivity,
  ...[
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
  })),
];
