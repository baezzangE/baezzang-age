import { api, postJson } from "./clubsite-api.js";

const loginView = document.querySelector("#login-view");
const loginForm = document.querySelector("#login-form");
const loginStatus = document.querySelector("#login-status");
const dashboard = document.querySelector("#dashboard");
const year = document.querySelector("#admin-year");
const postList = document.querySelector("#post-list");
const listStatus = document.querySelector("#list-status");
const editor = document.querySelector("#editor");
const form = document.querySelector("#activity-form");
const editorStatus = document.querySelector("#editor-status");
const imageInput = document.querySelector("#images");
const choosePhotos = document.querySelector("#choose-photos");
const mainPreview = document.querySelector("#main-preview");
const previewList = document.querySelector("#photo-previews");
const captionLength = document.querySelector("#caption-length");
const saveButton = document.querySelector("#save-post");
const logoutButton = document.querySelector("#logout");
const seoulDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul" });
let editing;
let retainedImages = [];
let selectedFiles = [];
let activePhoto = 0;
let previewUrls = [];
let listRequest = 0;

function show(view) {
  loginView.hidden = view !== loginView;
  dashboard.hidden = view !== dashboard;
  editor.hidden = view !== editor;
  document.querySelector("#startup-status").hidden = true;
}

function showLogin(message = "") {
  listRequest++;
  postList.replaceChildren();
  resetEditor();
  editing = null;
  loginForm.reset();
  loginStatus.textContent = message;
  show(loginView);
}

function postImages(post) {
  if (post?.imageUrls?.length) return post.imageUrls;
  return post?.imageUrl ? [post.imageUrl] : [];
}

function renderPreviews() {
  previewUrls.forEach((url) => URL.revokeObjectURL(url));
  previewUrls = [];
  previewList.replaceChildren();
  const previews = [
    ...retainedImages.map((url, index) => ({
      url,
      remove: () => { retainedImages.splice(index, 1); },
    })),
    ...selectedFiles.map((file, index) => {
      const url = URL.createObjectURL(file);
      previewUrls.push(url);
      return {
        url,
        remove: () => { selectedFiles.splice(index, 1); },
      };
    }),
  ];
  previewList.hidden = !previews.length;
  mainPreview.hidden = !previews.length;
  if (!previews.length) mainPreview.removeAttribute("src");

  function selectPhoto(index) {
    activePhoto = index;
    mainPreview.src = previews[index].url;
    mainPreview.alt = `선택한 사진 ${index + 1}`;
    previewList.querySelectorAll(".preview-select").forEach((button, position) => {
      button.setAttribute("aria-pressed", String(position === index));
    });
  }

  previews.forEach(({ url, remove }, index) => {
    const item = document.createElement("li");
    const image = document.createElement("img");
    image.src = url;
    image.alt = "";
    const select = document.createElement("button");
    select.type = "button";
    select.className = "preview-select";
    select.setAttribute("aria-label", `사진 ${index + 1} 미리 보기`);
    select.addEventListener("click", () => selectPhoto(index));
    select.append(image);
    const button = document.createElement("button");
    button.type = "button";
    button.className = "preview-remove";
    button.textContent = "×";
    button.setAttribute("aria-label", `사진 ${index + 1} 삭제`);
    button.addEventListener("click", () => {
      remove();
      if (index < activePhoto) activePhoto--;
      renderPreviews();
      choosePhotos.focus();
    });
    item.append(select, button);
    previewList.append(item);
  });
  if (previews.length) selectPhoto(Math.min(activePhoto, previews.length - 1));
}

function updateCaptionLength() {
  captionLength.textContent = `${form.elements.content.value.length}/2200`;
}

function resetEditor() {
  form.reset();
  retainedImages = [];
  selectedFiles = [];
  activePhoto = 0;
  renderPreviews();
  updateCaptionLength();
}

function openEditor(post = null) {
  resetEditor();
  editing = post ? { post, year: year.value } : null;
  retainedImages = [...postImages(post)];
  form.elements.title.value = post?.title ?? "";
  form.elements.activityDate.value = post?.activityDate ?? seoulDate.format(new Date());
  form.elements.content.value = post?.content ?? "";
  updateCaptionLength();
  document.querySelector("#editor-title").textContent = post ? "활동기록 수정" : "새 활동기록 만들기";
  saveButton.textContent = post ? "저장하기" : "공유하기";
  editorStatus.textContent = "";
  renderPreviews();
  show(editor);
  form.elements.title.focus();
}

function postUrl(post) {
  return `/api/admin/activities/${encodeURIComponent(post.id)}`;
}

function revisionHeaders(post) {
  if (post.revision == null || post.revision === "") {
    throw new Error("게시물의 수정 버전을 받지 못했어요. 목록을 새로 불러와 주세요.");
  }
  return { "If-Match": `"${post.revision}"` };
}

function renderPost(post) {
  const row = document.createElement("li");
  row.className = "post-row";
  const [thumbnail] = postImages(post);
  if (thumbnail) {
    const image = document.createElement("img");
    image.src = thumbnail;
    image.alt = "";
    image.loading = "lazy";
    row.append(image);
  }
  const text = document.createElement("div");
  const title = document.createElement("strong");
  title.textContent = post.title;
  text.append(title);
  if (post.activityDate) {
    const date = document.createElement("time");
    date.dateTime = post.activityDate;
    date.textContent = post.activityDate;
    text.append(date);
  }
  const actions = document.createElement("div");
  actions.className = "post-actions";
  const edit = document.createElement("button");
  edit.type = "button";
  edit.textContent = "수정";
  edit.setAttribute("aria-label", `${post.title} 수정`);
  edit.addEventListener("click", () => openEditor(post));
  const remove = document.createElement("button");
  remove.className = "delete";
  remove.type = "button";
  remove.textContent = "삭제";
  remove.setAttribute("aria-label", `${post.title} 삭제`);
  remove.addEventListener("click", async () => {
    if (!window.confirm(`‘${post.title}’ 게시물을 삭제할까요?`)) return;
    const originalYear = year.value;
    edit.disabled = remove.disabled = true;
    try {
      await api(postUrl(post), { method: "DELETE", headers: revisionHeaders(post) });
    } catch (error) {
      if (error.status === 401) showLogin(error.message);
      else if (error.status === 409) await refreshDashboard(originalYear, error.message);
      else listStatus.textContent = error.message;
      return;
    } finally {
      edit.disabled = remove.disabled = false;
    }
    await refreshDashboard(year.value, "게시물을 삭제했어요.");
  });
  actions.append(edit, remove);
  row.append(text, actions);
  return row;
}

async function loadPosts(message = "") {
  const request = ++listRequest;
  postList.replaceChildren();
  if (!year.value) {
    listStatus.textContent = message || "등록된 게시물이 없어요.";
    return;
  }
  listStatus.textContent = "게시물을 불러오는 중이에요.";
  try {
    const posts = await api(`/api/activities?year=${encodeURIComponent(year.value)}`);
    if (request !== listRequest) return;
    postList.replaceChildren(...posts.map(renderPost));
    listStatus.textContent = message || (posts.length ? "" : "등록된 게시물이 없어요.");
  } catch {
    if (request === listRequest) {
      listStatus.textContent = [message, "게시물 목록을 불러오지 못했어요."].filter(Boolean).join(" ");
    }
  }
}

async function refreshDashboard(preferredYear, message = "") {
  const request = ++listRequest;
  listStatus.textContent = "활동 연도를 불러오는 중이에요.";
  year.disabled = true;
  postList.replaceChildren();
  try {
    const years = await api("/api/activities/years");
    if (request !== listRequest) return;
    year.replaceChildren(...years.map((value) => new Option(`${value}년`, value)));
    if (years.map(String).includes(preferredYear)) year.value = preferredYear;
  } catch {
    if (request === listRequest) {
      listStatus.textContent = [message, "활동 연도를 불러오지 못했어요."].filter(Boolean).join(" ");
    }
    return;
  } finally {
    if (request === listRequest) year.disabled = false;
  }
  await loadPosts(message);
}

loginForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const fields = loginForm.querySelector("fieldset");
  if (fields.disabled) return;
  const credentials = Object.fromEntries(new FormData(loginForm));
  fields.disabled = true;
  loginStatus.textContent = "로그인하는 중이에요.";
  try {
    await postJson("/api/admin/session", credentials);
    loginForm.reset();
    show(dashboard);
    await refreshDashboard();
  } catch (error) {
    loginStatus.textContent = error.message;
    loginForm.elements.password.value = "";
  } finally {
    fields.disabled = false;
  }
});

logoutButton.addEventListener("click", async () => {
  logoutButton.disabled = true;
  try {
    await api("/api/admin/session", { method: "DELETE" });
    showLogin();
  } catch (error) {
    listStatus.textContent = error.message;
  } finally {
    logoutButton.disabled = false;
  }
});

year.addEventListener("change", () => void loadPosts());
document.querySelector("#new-post").addEventListener("click", () => openEditor());
document.querySelector("#cancel-edit").addEventListener("click", () => {
  resetEditor();
  show(dashboard);
});
choosePhotos.addEventListener("click", () => imageInput.click());
imageInput.addEventListener("change", () => {
  const files = [...imageInput.files];
  imageInput.value = "";
  if (!files.length) return;
  const existing = retainedImages.length + selectedFiles.length;
  if (existing + files.length > 8 || files.some((file) => file.size > 8 * 1024 * 1024)) {
    editorStatus.textContent = "사진은 최대 8장, 한 장당 8MiB까지 추가할 수 있어요.";
    return;
  }
  if ([...selectedFiles, ...files].reduce((total, file) => total + file.size, 0) > 32 * 1024 * 1024) {
    editorStatus.textContent = "한 번에 올리는 새 사진의 전체 크기는 32MiB 이하여야 해요.";
    return;
  }
  activePhoto = existing;
  selectedFiles.push(...files);
  editorStatus.textContent = "";
  renderPreviews();
});
form.elements.content.addEventListener("input", updateCaptionLength);

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const fields = form.querySelector("fieldset");
  if (fields.disabled) return;
  const body = new FormData(form);
  const title = String(body.get("title")).trim();
  if (!title) {
    editorStatus.textContent = "제목을 입력해 주세요.";
    form.elements.title.focus();
    return;
  }
  body.set("title", title);
  const activityDate = form.elements.activityDate.value;
  selectedFiles.forEach((file) => body.append("images", file));
  retainedImages.forEach((url) => body.append("retainedImageUrls", url));
  const original = editing;
  fields.disabled = true;
  editorStatus.textContent = "게시물을 저장하는 중이에요.";
  let saved;
  try {
    saved = await api(original ? postUrl(original.post) : "/api/admin/activities", {
      method: original ? "PUT" : "POST",
      headers: original ? revisionHeaders(original.post) : undefined,
      body,
    });
  } catch (error) {
    if (error.status === 401) showLogin(error.message);
    else if (error.status === 409 && original) {
      show(dashboard);
      await refreshDashboard(original.year, error.message);
    } else editorStatus.textContent = error.message;
    return;
  } finally {
    fields.disabled = false;
  }
  resetEditor();
  show(dashboard);
  await refreshDashboard((saved?.activityDate ?? activityDate).slice(0, 4), original ? "수정했어요." : "등록했어요.");
});

async function init() {
  document.querySelector("#startup-status").textContent = "관리자 세션을 확인하는 중이에요.";
  try {
    const session = await api("/api/admin/session");
    if (session?.loggedIn) {
      show(dashboard);
      await refreshDashboard();
    } else showLogin();
  } catch (error) {
    showLogin(error.message);
  }
}

void init();
