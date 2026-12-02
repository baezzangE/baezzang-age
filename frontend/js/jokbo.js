import { api, postJson } from "./clubsite-api.js";

const verification = document.querySelector("#jokbo-verification");
const library = document.querySelector("#jokbo-library");
const libraryTitle = document.querySelector("#library-title");
const libraryEmpty = document.querySelector("#library-empty");
const libraryFiles = document.querySelector("#library-files");
const logout = document.querySelector("#library-logout");
const emailForm = document.querySelector("#email-form");
const codeForm = document.querySelector("#code-form");
const email = document.querySelector("#email");
const code = document.querySelector("#code");
const codeLabel = codeForm.querySelector("label");
const send = emailForm.querySelector("button");
const verify = codeForm.querySelector("button");
const changeEmail = document.querySelector("#change-email");
const status = document.querySelector("#jokbo-status");
let requestedEmail;
let verified = false;
const openLabel = verify.textContent;

async function submit(action) {
  if (send.disabled) return;
  send.disabled = verify.disabled = changeEmail.disabled = logout.disabled = true;
  status.textContent = "처리 중이에요…";
  try {
    await action();
  } catch (error) {
    status.textContent = error.message;
  } finally {
    send.disabled = verify.disabled = changeEmail.disabled = logout.disabled = false;
  }
}

async function loadLibrary() {
  const result = await api("/api/archive");
  if (!Array.isArray(result?.files)) {
    throw new Error("자료집 목록을 확인할 수 없어요.");
  }
  libraryFiles.replaceChildren(...result.files.map((filename) => {
    const row = document.createElement("li");
    const link = document.createElement("a");
    link.href = "/api/archive/download?" + new URLSearchParams({ filename });
    link.textContent = filename;
    row.append(link);
    return row;
  }));
  libraryEmpty.hidden = result.files.length > 0;
  libraryFiles.hidden = result.files.length === 0;
  status.textContent = "";
  verification.hidden = true;
  library.hidden = false;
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
    changeEmail.hidden = false;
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
  libraryFiles.replaceChildren();
  verification.hidden = false;
  emailForm.reset();
  codeForm.reset();
  email.readOnly = false;
  emailForm.hidden = false;
  codeForm.hidden = true;
  changeEmail.hidden = true;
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

changeEmail.addEventListener("click", () => {
  if (!verified) {
    resetEmailForm();
    return;
  }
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
