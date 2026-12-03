import { api, postJson } from "./clubsite-api.js";

const verification = document.querySelector("#jokbo-verification");
const library = document.querySelector("#jokbo-library");
const libraryTitle = document.querySelector("#library-title");
const librarySemesters = document.querySelector("#library-semesters");
const semesterTemplate = document.querySelector("#library-semester-template");
const libraryExtra = document.querySelector("#library-extra");
const libraryFiles = document.querySelector("#library-files");
const logout = document.querySelector("#library-logout");
const emailForm = document.querySelector("#email-form");
const codeForm = document.querySelector("#code-form");
const email = document.querySelector("#email");
const code = document.querySelector("#code");
const codeLabel = codeForm.querySelector("label");
const send = emailForm.querySelector("button");
const verify = codeForm.querySelector("button");
const status = document.querySelector("#jokbo-status");
const alphabetical = new Intl.Collator("ko", { numeric: true });
let requestedEmail;
let verified = false;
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

function examFiles(attachments, filenames, available, assigned) {
  const files = [...new Set(filenames ?? [])].filter((filename) => available.has(filename));
  files.forEach((filename) => assigned.add(filename));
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

function renderSemester(number, courses, available, assigned) {
  const semester = semesterTemplate.content.cloneNode(true);
  const title = semester.querySelector(".library-semester-title");
  title.id = `library-semester-${number}`;
  title.textContent = `${number}학기`;
  semester.querySelector(".library-table-scroll").setAttribute("aria-labelledby", title.id);
  semester.querySelector("table").setAttribute("aria-labelledby", title.id);
  const rows = semester.querySelector("tbody");
  const tools = semester.querySelector(".library-tools");
  const search = semester.querySelector(".library-search");
  const filter = semester.querySelector(".library-filter");
  const sort = semester.querySelector(".library-sort");
  const subjects = courses.filter((course) => course?.name?.trim()).map((course) => ({
    ...course,
    midterm: examFiles(course.midtermAttachments, course.midterm, available, assigned),
    final: examFiles(course.finalAttachments, course.finalExam, available, assigned),
  }));
  tools.hidden = !subjects.length;
  tools.setAttribute("role", "group");
  tools.setAttribute("aria-label", `${number}학기 목록 도구`);

  function updateRows() {
    const query = search.value.trim().toLocaleLowerCase("ko");
    const visible = subjects.filter((course) => {
      const matchesText = [course.name, course.professor ?? ""]
        .some((value) => value.toLocaleLowerCase("ko").includes(query));
      return matchesText && (filter.value === "all" || course[filter.value].length);
    });
    if (sort.value === "name" || sort.value === "professor") {
      visible.sort((a, b) => alphabetical.compare(a[sort.value] || a.name, b[sort.value] || b.name));
    }
    rows.replaceChildren();
    for (const course of visible) {
      const row = rows.insertRow();
      const name = document.createElement("th");
      name.scope = "row";
      name.textContent = course.name;
      row.append(name);
      row.insertCell().textContent = course.professor ?? "";
      renderExam(row.insertCell(), course.midterm);
      renderExam(row.insertCell(), course.final);
      row.insertCell().textContent = course.memo ?? "";
    }
    if (!visible.length) {
      const empty = rows.insertRow().insertCell();
      empty.colSpan = 5;
      empty.className = "library-semester-empty";
      empty.textContent = subjects.length ? "조건에 맞는 과목이 없어요." : "등록된 과목이 없어요.";
    }
  }
  search.addEventListener("input", updateRows);
  filter.addEventListener("change", updateRows);
  sort.addEventListener("change", updateRows);
  updateRows();
  return semester;
}

async function loadLibrary() {
  const result = await api("/api/archive");
  if (!Array.isArray(result?.files)) {
    throw new Error("자료집 목록을 확인할 수 없어요.");
  }
  const available = new Set(result.files);
  const assigned = new Set();
  const managed = result.courses ?? [];
  librarySemesters.replaceChildren(
    renderSemester(1, [...managed.filter((course) => course.semester === 1), ...(result.firstSemester ?? [])], available, assigned),
    renderSemester(2, [...managed.filter((course) => course.semester === 2), ...(result.secondSemester ?? [])], available, assigned),
  );
  const remaining = result.files.filter((filename) => !assigned.has(filename));
  libraryFiles.replaceChildren(...fileLinks(remaining.map((filename) => ({ filename }))));
  libraryExtra.hidden = remaining.length === 0;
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
  library.hidden = true;
  logout.hidden = true;
  librarySemesters.replaceChildren();
  libraryFiles.replaceChildren();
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

loadLibrary().catch((error) => {
  if (error.status !== 401) status.textContent = error.message;
}).finally(() => {
  send.disabled = false;
});
