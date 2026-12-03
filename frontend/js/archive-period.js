export const currentArchiveYear = Number(new Intl.DateTimeFormat("en", {
  timeZone: "Asia/Seoul",
  year: "numeric",
}).format(new Date()));

export function setArchiveYears(select, courses, selectedYear, extraYears = []) {
  const recentYears = Array.from({ length: 5 }, (_, index) => currentArchiveYear - index);
  const years = new Set([...recentYears, ...courses.map((course) => course.academicYear), ...extraYears]);
  const available = [...years].filter(Number.isInteger).sort((a, b) => b - a);
  select.replaceChildren(...available.map((year) => new Option(`${year}년`, year)));
  select.value = String(years.has(Number(selectedYear)) ? selectedYear : currentArchiveYear);
}

export function setArchiveGrades(select) {
  select.replaceChildren(...[1, 2, 3, 4].map((grade) => new Option(`${grade}학년`, grade)));
}

export function matchesArchivePeriod(course, year, grade) {
  return course.academicYear === Number(year) && course.grade === Number(grade);
}
