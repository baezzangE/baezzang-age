import { api, postJson } from "./clubsite-api.js";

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
  send.disabled = verify.disabled = changeEmail.disabled = true;
  status.textContent = "처리 중이에요…";
  try {
    await action();
  } catch (error) {
    status.textContent = error.message;
  } finally {
    send.disabled = verify.disabled = changeEmail.disabled = false;
  }
}

send.disabled = false;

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
  email.readOnly = false;
  emailForm.hidden = false;
  codeForm.hidden = true;
  changeEmail.hidden = true;
  send.textContent = "인증번호 받기";
  status.textContent = "";
  email.focus();
}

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
      verify.textContent = "노션 자료실 열기";
    }
    const result = await api("/api/archive").catch((error) => {
      if (error.status === 401) resetEmailForm();
      throw error;
    });
    const url = typeof result?.url === "string" && URL.canParse(result.url) && new URL(result.url);
    if (!url || url.protocol !== "https:" || url.username || url.password) {
      throw new Error("자료실 주소를 확인할 수 없어요. 관리자에게 문의해 주세요.");
    }
    status.textContent = "인증되었어요. 노션 자료실을 여는 중이에요.";
    location.assign(url.href);
  });
});
