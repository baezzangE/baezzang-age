import { api, postJson } from "./clubsite-api.js";

const loginView = document.querySelector("#login-view");
const emailForm = document.querySelector("#email-form");
const codeForm = document.querySelector("#code-form");
const email = document.querySelector("#email");
const code = document.querySelector("#code");
const emailFields = document.querySelector("#email-fields");
const codeFields = document.querySelector("#code-fields");
const sendCode = document.querySelector("#send-code");
const loginStatus = document.querySelector("#login-status");
const startupStatus = document.querySelector("#startup-status");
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
let requestedEmail;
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
  startupStatus.hidden = true;
}

function resetLogin() {
  requestedEmail = undefined;
  emailForm.reset();
  codeForm.reset();
  email.readOnly = false;
  codeForm.hidden = true;
  sendCode.textContent = "인증번호 받기";
}

function showLogin(message = "") {
  listRequest++;
  postList.replaceChildren();
  resetEditor();
  editing = null;
  resetLogin();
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
  editing = post;
  retainedImages = [...postImages(post)];
  form.elements.title.value = post?.title ?? "";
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
  return `/api/activities/${encodeURIComponent(post.id)}`;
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
    edit.disabled = remove.disabled = true;
    try {
      await api(postUrl(post), { method: "DELETE" });
    } catch (error) {
      if (error.status === 401) showLogin(error.message);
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

async function submitLogin(message, action) {
  if (emailFields.disabled) return;
  emailFields.disabled = codeFields.disabled = true;
  loginStatus.textContent = message;
  try {
    await action();
  } catch (error) {
    loginStatus.textContent = error.message;
  } finally {
    emailFields.disabled = codeFields.disabled = false;
  }
}

emailForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  await submitLogin("인증번호를 요청하는 중이에요.", async () => {
    const address = email.value.trim().toLowerCase();
    await postJson("/api/auth/email/request", { email: address });
    requestedEmail = address;
    email.readOnly = true;
    codeForm.reset();
    codeForm.hidden = false;
    sendCode.textContent = "인증번호 다시 받기";
    loginStatus.textContent = "동아리에 등록된 이메일이면 인증번호가 도착해요. 5분 안에 입력해 주세요.";
  });
  if (!codeForm.hidden) code.focus();
});

codeForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (!requestedEmail) return;
  await submitLogin("인증번호를 확인하는 중이에요.", async () => {
    await postJson("/api/auth/email/verify", { email: requestedEmail, code: code.value });
    resetLogin();
    await openSession();
  });
});

document.querySelector("#change-email").addEventListener("click", () => {
  resetLogin();
  loginStatus.textContent = "";
  email.focus();
});

logoutButton.addEventListener("click", async () => {
  logoutButton.disabled = true;
  try {
    await api("/api/auth/logout", { method: "POST" });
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
  if (existing + files.length > 10 || files.some((file) => file.size > 4 * 1024 * 1024)) {
    editorStatus.textContent = "사진은 최대 10장, 한 장당 4MiB까지 추가할 수 있어요.";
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
  const title = form.elements.title.value.trim();
  if (!title) {
    editorStatus.textContent = "제목을 입력해 주세요.";
    form.elements.title.focus();
    return;
  }
  const original = editing;
  const activity = {
    title,
    content: form.elements.content.value,
    activityDate: original?.activityDate ?? seoulDate.format(new Date()),
    imageUrls: retainedImages,
  };
  const body = new FormData();
  body.append("activity", new Blob([JSON.stringify(activity)], { type: "application/json" }));
  selectedFiles.forEach((file) => body.append("photos", file));
  fields.disabled = true;
  editorStatus.textContent = "게시물을 저장하는 중이에요.";
  let saved;
  try {
    saved = await api(original ? postUrl(original) : "/api/activities", {
      method: original ? "PUT" : "POST",
      body,
    });
  } catch (error) {
    if (error.status === 401) showLogin(error.message);
    else editorStatus.textContent = error.message;
    return;
  } finally {
    fields.disabled = false;
  }
  resetEditor();
  show(dashboard);
  await refreshDashboard(saved?.activityDate?.slice(0, 4) ?? activity.activityDate.slice(0, 4),
    original ? "수정했어요." : "등록했어요.");
});

async function openSession() {
  const session = await api("/api/auth/session", { signal: AbortSignal.timeout(5000) });
  if (session?.publisher === true) {
    resetLogin();
    show(dashboard);
    await refreshDashboard();
  } else if (session?.publisher === false) {
    showLogin("활동기록을 관리하려면 운영진 이메일로 인증해 주세요.");
  } else {
    throw new Error("관리자 권한을 확인할 수 없어요. 사이트 서버의 /admin 주소에서 다시 열어 주세요.");
  }
}

async function init() {
  startupStatus.textContent = "관리자 세션을 확인하는 중이에요.";
  try {
    await openSession();
  } catch (error) {
    showLogin(error.status === 401 ? "" : error.message);
  }
}

void init();
