import { api, postJson } from "./clubsite-api.js";
import { setArchiveGrades } from "./archive-period.js";

const verification = document.querySelector("#jokbo-verification");
const library = document.querySelector("#jokbo-library");
const libraryTitle = document.querySelector("#library-title");
const librarySemesters = document.querySelector("#library-semesters");
const semesterTemplate = document.querySelector("#library-semester-template");
const grade = document.querySelector("#library-grade");
const logout = document.querySelector("#library-logout");
const emailForm = document.querySelector("#email-form");
const codeForm = document.querySelector("#code-form");
const email = document.querySelector("#email");
const code = document.querySelector("#code");
const codeLabel = codeForm.querySelector("label");
const send = emailForm.querySelector("button");
const verify = codeForm.querySelector("button");
const status = document.querySelector("#jokbo-status");
const requestedGrade = new URLSearchParams(location.search).get("grade");
const initialGrade = /^[1-4]$/.test(requestedGrade ?? "") ? requestedGrade : "1";
let requestedEmail;
let verified = false;
let archive;
const openLabel = verify.textContent;

async function submit(action) {
  if (send.disabled) return;
  send.disabled = verify.disabled = logout.disabled = true;
  status.textContent = "처리 중이에요…";
  try {
    await action();
  } catch (error) {
    status.textContent = error.message;
  } finally {
    send.disabled = verify.disabled = logout.disabled = false;
  }
}

function fileLinks(files) {
  return files.map(({ filename, id }) => {
    const row = document.createElement("li");
    const link = document.createElement("a");
    const label = document.createElement("span");
    link.className = "library-file";
    link.dataset.format = filename.match(/\.([a-z0-9]{1,5})$/i)?.[1].toUpperCase() ?? "파일";
    link.title = filename;
    link.setAttribute("aria-label", filename);
    if (id == null) {
      link.href = "/api/archive/download?" + new URLSearchParams({ filename });
    } else {
      link.href = `/api/archive/files/${encodeURIComponent(id)}`;
      link.target = "_blank";
      link.rel = "noopener";
    }
    label.textContent = filename;
    link.append(label);
    row.append(link);
    return row;
  });
}

function examFiles(attachments, filenames, available) {
  const files = [...new Set(filenames ?? [])].filter((filename) => available.has(filename));
  return [...(attachments ?? []), ...files.map((filename) => ({ filename }))];
}

function renderExam(cell, coursesByYear, attachments, filenames, available) {
  for (const [year, courses] of coursesByYear) {
    const files = courses.flatMap((course) => examFiles(course[attachments], course[filenames], available));
    if (!files.length) continue;
    const group = document.createElement("div");
    group.className = "library-exam-group";
    const heading = document.createElement("span");
    heading.className = "library-exam-year";
    heading.textContent = `${year}년`;
    const links = document.createElement("ul");
    links.className = "library-file-list";
    links.setAttribute("role", "list");
    links.setAttribute("aria-label", `${year}년 자료`);
    links.replaceChildren(...fileLinks(files));
    group.append(heading, links);
    cell.append(group);
  }
}

function renderCourseText(cell, coursesByYear, field) {
  const entries = coursesByYear.flatMap(([year, courses]) =>
    [...new Set(courses.map((course) => course[field]?.trim()).filter(Boolean))]
      .map((text) => ({ year, text })));
  const values = new Set(entries.map(({ text }) => text));
  if (values.size <= 1) {
    cell.textContent = values.values().next().value ?? "";
    return;
  }
  for (const { year, text } of entries) {
    const line = document.createElement("div");
    line.textContent = `${year}년 · ${text}`;
    cell.append(line);
  }
}

function renderSemester(number, courses, available) {
  const semester = semesterTemplate.content.cloneNode(true);
  const title = semester.querySelector(".library-semester-title");
  title.id = `library-semester-${number}`;
  title.textContent = `${number}학기`;
  semester.querySelector(".library-table-scroll").setAttribute("aria-labelledby", title.id);
  semester.querySelector("table").setAttribute("aria-labelledby", title.id);
  const rows = semester.querySelector("tbody");

  const subjects = new Map();
  for (const course of courses) {
    const name = course?.name?.trim();
    if (!name) continue;
    const key = name.normalize("NFC").replace(/\s+/g, " ").toLowerCase();
    if (!subjects.has(key)) subjects.set(key, { name, years: new Map() });
    const { years } = subjects.get(key);
    if (!years.has(course.academicYear)) years.set(course.academicYear, []);
    years.get(course.academicYear).push(course);
  }

  for (const subject of subjects.values()) {
    const coursesByYear = [...subject.years].sort(([a], [b]) => a - b);
    const row = rows.insertRow();
    const name = document.createElement("th");
    name.scope = "row";
    name.textContent = subject.name;
    row.append(name);
    renderCourseText(row.insertCell(), coursesByYear, "professor");
    renderExam(row.insertCell(), coursesByYear, "midtermAttachments", "midterm", available);
    renderExam(row.insertCell(), coursesByYear, "finalAttachments", "finalExam", available);
    renderCourseText(row.insertCell(), coursesByYear, "memo");
  }

  if (!rows.rows.length) {
    const empty = rows.insertRow().insertCell();
    empty.colSpan = 5;
    empty.className = "library-semester-empty";
    empty.textContent = "등록된 과목이 없어요.";
  }
  return semester;
}

function renderLibrary() {
  const available = new Set(archive.files);
  const managed = archive.courses.filter((course) => course.grade === Number(grade.value));
  const showLegacy = Number(grade.value) === archive.legacyGrade;
  const semesters = [archive.firstSemester, archive.secondSemester].map((legacy, index) => {
    const number = index + 1;
    const courses = managed.filter((course) => course.semester === number);
    if (showLegacy) {
      courses.push(...(legacy ?? []).filter(Boolean).map((course) => ({ ...course, academicYear: archive.legacyAcademicYear })));
    }
    courses.sort((a, b) => b.academicYear - a.academicYear);
    return renderSemester(number, courses, available);
  });
  librarySemesters.replaceChildren(...semesters);
}

async function loadLibrary() {
  const result = await api("/api/archive");
  if (!Array.isArray(result?.files)) {
    throw new Error("자료집 목록을 확인할 수 없어요.");
  }
  archive = { ...result, courses: result.courses ?? [] };
  grade.value ||= initialGrade;
  renderLibrary();
  status.textContent = "";
  verification.hidden = true;
  library.hidden = false;
  logout.hidden = false;
}

emailForm.addEventListener("submit", (event) => {
  event.preventDefault();
  submit(async () => {
    const address = email.value.trim().toLowerCase();
    await postJson("/api/auth/email/request", { email: address });
    requestedEmail = address;
    verified = false;
    code.hidden = false;
    code.required = true;
    codeLabel.hidden = false;
    verify.textContent = openLabel;
    email.readOnly = true;
    codeForm.hidden = false;
    code.value = "";
    send.textContent = "인증번호 다시 받기";
    status.textContent = "동아리에 등록된 이메일이면 인증번호가 도착해요. 5분 안에 입력해 주세요.";
    code.focus();
  });
});

function resetEmailForm() {
  requestedEmail = undefined;
  verified = false;
  archive = undefined;
  grade.value = initialGrade;
  library.hidden = true;
  logout.hidden = true;
  librarySemesters.replaceChildren();
  verification.hidden = false;
  emailForm.reset();
  codeForm.reset();
  email.readOnly = false;
  emailForm.hidden = false;
  codeForm.hidden = true;
  send.textContent = "인증번호 받기";
  status.textContent = "";
  email.focus();
}

logout.addEventListener("click", () => {
  submit(async () => {
    await api("/api/auth/logout", { method: "POST" });
    resetEmailForm();
  });
});

codeForm.addEventListener("submit", (event) => {
  event.preventDefault();
  submit(async () => {
    if (!verified) {
      if (!requestedEmail) return;
      await postJson("/api/auth/email/verify", { email: requestedEmail, code: code.value });
      verified = true;
      emailForm.hidden = true;
      code.hidden = true;
      code.required = false;
      codeLabel.hidden = true;
      verify.textContent = "자료집 다시 불러오기";
    }
    await loadLibrary().catch((error) => {
      if (error.status === 401) resetEmailForm();
      throw error;
    });
    libraryTitle.focus();
  });
});

setArchiveGrades(grade);
grade.value = initialGrade;
grade.addEventListener("change", renderLibrary);
loadLibrary().catch((error) => {
  if (error.status !== 401) status.textContent = error.message;
}).finally(() => {
  send.disabled = false;
});
