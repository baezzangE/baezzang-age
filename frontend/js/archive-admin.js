import { api } from "./clubsite-api.js";
import { currentArchiveYear, matchesArchivePeriod, setArchiveGrades, setArchiveYears } from "./archive-period.js";

const endpoint = "/api/admin/archive/courses";
const dashboard = document.querySelector("#dashboard");
const startup = document.querySelector("#archive-startup");
const status = document.querySelector("#archive-status");
const dialog = document.querySelector("#archive-editor");
const form = document.querySelector("#archive-form");
const formStatus = document.querySelector("#archive-form-status");
const yearFilter = document.querySelector("#archive-year");
const gradeFilter = document.querySelector("#archive-grade");
const preview = document.querySelector("#archive-preview");
const { academicYear, grade, semester, position, name, professor, memo } = form.elements;
const fieldset = form.querySelector("fieldset");
const add = document.querySelector("#archive-add");
const logout = document.querySelector("#archive-logout");
const removed = new Set();
let courses = [];
let editing;
let saving = false;

function renderPositions(selected) {
  const others = courses.filter((course) => matchesArchivePeriod(course, academicYear.value, grade.value)
    && course.semester === Number(semester.value) && course.id !== editing?.id);
  position.replaceChildren(
    ...others.map((course, index) => new Option(`${index + 1}번 · ${course.name} 앞`, index + 1)),
    new Option(`${others.length + 1}번 · 맨 뒤`, others.length + 1),
  );
  position.value = String(selected ?? others.length + 1);
}

function renderAttachments(selector, files = []) {
  const list = document.querySelector(selector);
  list.replaceChildren(...files.map((file) => {
    const item = document.createElement("li");
    const link = document.createElement("a");
    link.textContent = file.filename;
    link.href = `/api/archive/files/${encodeURIComponent(file.id)}`;
    link.target = "_blank";
    link.rel = "noopener";
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = "제거";
    button.setAttribute("aria-label", `${file.filename} 제거`);
    button.addEventListener("click", () => {
      const keep = removed.delete(file.id);
      if (!keep) removed.add(file.id);
      item.classList.toggle("archive-removed", !keep);
      button.textContent = keep ? "제거" : "되돌리기";
      button.setAttribute("aria-label", `${file.filename} ${button.textContent}`);
    });
    item.append(link, button);
    return item;
  }));
}

function openEditor(course) {
  editing = course;
  removed.clear();
  form.reset();
  academicYear.value = String(course?.academicYear ?? (yearFilter.value || currentArchiveYear));
  grade.value = String(course?.grade ?? gradeFilter.value);
  semester.value = String(course?.semester ?? 1);
  name.value = course?.name ?? "";
  professor.value = course?.professor ?? "";
  memo.value = course?.memo ?? "";
  renderPositions(course?.position);
  renderAttachments("#archive-midterm-files", course?.midtermAttachments);
  renderAttachments("#archive-final-files", course?.finalAttachments);
  document.querySelector("#archive-editor-title").textContent = course ? "과목 수정" : "과목 추가";
  formStatus.textContent = "";
  dialog.showModal();
}

function headers(course) {
  return { "If-Match": `"${course.revision}"` };
}

function handleError(error, target) {
  if (error.status === 401) location.assign("/admin");
  else target.textContent = error.message;
}

async function removeCourse(course, button) {
  if (!window.confirm(`‘${course.name}’ 과목과 등록된 파일을 삭제할까요?`)) return;
  button.disabled = true;
  try {
    await api(`${endpoint}/${course.id}`, { method: "DELETE", headers: headers(course) });
    await refresh("과목을 삭제했어요.");
  } catch (error) {
    handleError(error, status);
  } finally {
    button.disabled = false;
  }
}

function renderCourse(course) {
  const row = document.createElement("li");
  const body = document.createElement("div");
  const title = document.createElement("strong");
  title.textContent = course.name;
  const details = document.createElement("p");
  details.className = "status";
  details.textContent = [course.professor, `중간 ${course.midtermAttachments.length}개`, `기말 ${course.finalAttachments.length}개`]
    .filter(Boolean).join(" · ");
  body.append(title, details);
  const actions = document.createElement("div");
  actions.className = "post-actions";
  const edit = document.createElement("button");
  edit.type = "button";
  edit.textContent = "수정";
  edit.setAttribute("aria-label", `${course.name} 수정`);
  edit.addEventListener("click", () => openEditor(course));
  const remove = document.createElement("button");
  remove.type = "button";
  remove.textContent = "삭제";
  remove.className = "delete";
  remove.setAttribute("aria-label", `${course.name} 삭제`);
  remove.addEventListener("click", () => void removeCourse(course, remove));
  actions.append(edit, remove);
  row.append(body, actions);
  return row;
}

function renderCourseLists() {
  preview.href = "/html/jokbo.html?" + new URLSearchParams({ grade: gradeFilter.value });
  const selectedCourses = courses.filter((course) => matchesArchivePeriod(course, yearFilter.value, gradeFilter.value));
  for (const [index, selector] of ["#archive-first", "#archive-second"].entries()) {
    const list = document.querySelector(selector);
    const term = selectedCourses.filter((course) => course.semester === index + 1);
    list.replaceChildren(...term.map(renderCourse));
    if (!term.length) {
      const empty = document.createElement("li");
      empty.className = "archive-empty";
      empty.textContent = "등록된 과목이 없어요.";
      list.append(empty);
    }
  }
}

async function refresh(message = "", selectedYear = yearFilter.value, selectedGrade = gradeFilter.value) {
  add.disabled = true;
  try {
    courses = await api(endpoint);
    setArchiveYears(yearFilter, courses, selectedYear, selectedYear ? [Number(selectedYear)] : []);
    gradeFilter.value = selectedGrade || "1";
    renderCourseLists();
    status.textContent = message;
  } catch (error) {
    handleError(error, status);
  } finally {
    add.disabled = false;
  }
}

setArchiveGrades(gradeFilter);
setArchiveGrades(grade);
yearFilter.addEventListener("change", renderCourseLists);
gradeFilter.addEventListener("change", renderCourseLists);
for (const field of [academicYear, grade, semester]) {
  field.addEventListener("change", () => renderPositions());
}
add.addEventListener("click", () => openEditor());
document.querySelector("#archive-cancel").addEventListener("click", () => dialog.close());
dialog.addEventListener("cancel", (event) => {
  if (saving) event.preventDefault();
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (saving) return;
  const body = new FormData(form);
  for (const field of ["midtermFiles", "finalFiles"]) {
    const files = form.elements[field].files;
    if (!files.length) body.delete(field);
    if (Array.from(files).some((file) => file.size > 8 * 1024 * 1024)) {
      formStatus.textContent = "자료는 파일당 8 MiB까지 등록할 수 있어요.";
      return;
    }
  }
  removed.forEach((id) => body.append("removeAttachmentIds", id));
  const destinationYear = academicYear.value;
  const destinationGrade = grade.value;
  saving = fieldset.disabled = true;
  formStatus.textContent = "저장 중이에요.";
  try {
    await api(editing ? `${endpoint}/${editing.id}` : endpoint, {
      method: editing ? "PUT" : "POST",
      headers: editing ? headers(editing) : undefined,
      body,
    });
    dialog.close();
    await refresh(editing ? "과목을 수정했어요." : "과목을 추가했어요.", destinationYear, destinationGrade);
  } catch (error) {
    handleError(error, formStatus);
  } finally {
    saving = fieldset.disabled = false;
  }
});

logout.addEventListener("click", async () => {
  logout.disabled = true;
  try {
    await api("/api/admin/session", { method: "DELETE" });
    location.assign("/admin");
  } catch (error) {
    handleError(error, status);
    logout.disabled = false;
  }
});

async function init() {
  try {
    const session = await api("/api/admin/session");
    if (!session?.loggedIn) {
      location.replace("/admin");
      return;
    }
    dashboard.hidden = false;
    startup.hidden = true;
    await refresh();
  } catch (error) {
    handleError(error, startup);
  }
}

void init();
