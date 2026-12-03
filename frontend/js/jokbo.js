import { api, postJson } from "./clubsite-api.js";
import { matchesArchivePeriod, setArchiveGrades, setArchiveYears } from "./archive-period.js";

const verification = document.querySelector("#jokbo-verification");
const library = document.querySelector("#jokbo-library");
const libraryTitle = document.querySelector("#library-title");
const librarySemesters = document.querySelector("#library-semesters");
const semesterTemplate = document.querySelector("#library-semester-template");
const year = document.querySelector("#library-year");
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

function renderExam(cell, files) {
  if (!files.length) return;
  const links = document.createElement("ul");
  links.className = "library-file-list";
  links.setAttribute("role", "list");
  links.replaceChildren(...fileLinks(files));
  cell.append(links);
}

function renderSemester(number, courses, available) {
  const semester = semesterTemplate.content.cloneNode(true);
  const title = semester.querySelector(".library-semester-title");
  title.id = `library-semester-${number}`;
  title.textContent = `${number}학기`;
  semester.querySelector(".library-table-scroll").setAttribute("aria-labelledby", title.id);
  semester.querySelector("table").setAttribute("aria-labelledby", title.id);
  const rows = semester.querySelector("tbody");

  for (const course of courses) {
    if (!course?.name?.trim()) continue;
    const row = rows.insertRow();
    const name = document.createElement("th");
    name.scope = "row";
    name.textContent = course.name;
    row.append(name);
    row.insertCell().textContent = course.professor ?? "";
    renderExam(row.insertCell(), examFiles(course.midtermAttachments, course.midterm, available));
    renderExam(row.insertCell(), examFiles(course.finalAttachments, course.finalExam, available));
    row.insertCell().textContent = course.memo ?? "";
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
  const managed = archive.courses.filter((course) => matchesArchivePeriod(course, year.value, grade.value));
  const showLegacy = Number(year.value) === archive.legacyAcademicYear && Number(grade.value) === archive.legacyGrade;
  const firstSemester = showLegacy ? archive.firstSemester ?? [] : [];
  const secondSemester = showLegacy ? archive.secondSemester ?? [] : [];
  librarySemesters.replaceChildren(
    renderSemester(1, [...managed.filter((course) => course.semester === 1), ...firstSemester], available),
    renderSemester(2, [...managed.filter((course) => course.semester === 2), ...secondSemester], available),
  );
}

async function loadLibrary() {
  const result = await api("/api/archive");
  if (!Array.isArray(result?.files)) {
    throw new Error("자료집 목록을 확인할 수 없어요.");
  }
  archive = { ...result, courses: result.courses ?? [] };
  setArchiveYears(year, archive.courses, year.value, [archive.legacyAcademicYear]);
  grade.value ||= "1";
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
  year.replaceChildren();
  grade.value = "1";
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
year.addEventListener("change", renderLibrary);
grade.addEventListener("change", renderLibrary);
loadLibrary().catch((error) => {
  if (error.status !== 401) status.textContent = error.message;
}).finally(() => {
  send.disabled = false;
});
