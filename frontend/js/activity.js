import { archiveActivityDates, archiveYear, archivedActivities } from "./activity-archive.mjs";
import { api } from "./clubsite-api.js";

const activityDatePattern = /^(\d{4})-(\d{2})-(\d{2})$/;

async function fetchActivities(path) {
  const data = await api(path);
  if (!Array.isArray(data)) throw new Error("Invalid activity response");
  return data;
}

function initPhotoControls(card, photos, title, total) {
  const controls = card.querySelector(".photo-controls");
  const counter = controls.querySelector(".photo-count");
  const prev = controls.querySelector(".photo-prev");
  const next = controls.querySelector(".photo-next");
  const indicators = controls.querySelector(".photo-dots");
  const dots = indicators ? Array.from({ length: total }, () => document.createElement("span")) : [];
  indicators?.append(...dots);
  let current = 0;

  function update() {
    counter.textContent = `${current + 1}/${total}`;
    prev.setAttribute("aria-disabled", String(current === 0));
    next.setAttribute("aria-disabled", String(current === total - 1));
    dots.forEach((dot, index) => dot.classList.toggle("is-current", index === current));
  }

  function goTo(index) {
    if (index < 0 || index >= total) return;
    photos.scrollTo({ left: photos.children[index].offsetLeft, behavior: "instant" });
    current = index;
    update();
  }

  photos.tabIndex = 0;
  photos.setAttribute("role", "region");
  photos.setAttribute("aria-label", `${title} 사진 ${total}장`);
  photos.addEventListener("scroll", () => {
    const position = Math.round(photos.scrollLeft / photos.clientWidth);
    const visible = Math.max(0, Math.min(total - 1, position));
    if (!Number.isFinite(visible) || visible === current) return;
    current = visible;
    update();
  }, { passive: true });
  prev.addEventListener("click", () => goTo(current - 1));
  next.addEventListener("click", () => goTo(current + 1));
  update();
  controls.hidden = false;
}

function getActivityImages(activity) {
  return activity.imageUrls?.length ? activity.imageUrls : (activity.imageUrl ? [activity.imageUrl] : []);
}

function getActivityDate(activity) {
  const date = activity.activityDate || archiveActivityDates[activity.id];
  return activityDatePattern.test(date ?? "") ? date : "";
}

function populateActivityDetail(card, activity) {
  const title = card.querySelector("h2");
  title.textContent = activity.title;
  card.setAttribute("aria-labelledby", title.id);

  const date = card.querySelector(".detail-date");
  const activityDate = getActivityDate(activity);
  const dateParts = activityDatePattern.exec(activityDate);
  if (dateParts) {
    const [, year, month, day] = dateParts;
    date.dateTime = activityDate;
    date.textContent = `${year}년 ${Number(month)}월 ${Number(day)}일`;
    date.hidden = false;
  }

  const content = card.querySelector(".post-caption p");
  content.textContent = activity.content ?? "";
  content.hidden = !activity.content;

  const photos = card.querySelector(".activity-photos");
  const imageUrls = getActivityImages(activity);
  card.querySelector(".activity-media").hidden = !imageUrls.length;
  card.querySelector(".post-icon-strip").hidden = !imageUrls.length;
  card.querySelector(".detail-footer").hidden = !imageUrls.length && date.hidden;
  imageUrls.forEach((url, index) => {
    const image = document.createElement("img");
    image.className = "activity-photo";
    image.src = url;
    image.alt = `${activity.title} 사진 ${index + 1}`;
    image.loading = "lazy";
    image.decoding = "async";
    photos.append(image);
  });
  if (imageUrls.length > 1) initPhotoControls(card, photos, activity.title, imageUrls.length);
}

async function initActivityPage() {
  const yearFilter = document.querySelector(".year-filter");
  const yearSelect = document.querySelector("#activity-year");
  const emptyMessage = document.querySelector(".activity-empty");
  const cardsContainer = document.querySelector(".activity-records");
  const template = document.querySelector("#activity-post-template");
  const list = document.querySelector("#activity-list");
  const detail = document.querySelector("#activity-detail");
  const detailTemplate = document.querySelector("#activity-detail-template");
  const freshmanWelcomeActivity = archivedActivities.find(({ id }) => id === "archive-freshman-welcome");
  let latestRequest = 0;

  function openDetail(activity, trigger) {
    const listScroll = window.scrollY;
    const post = detailTemplate.content.firstElementChild.cloneNode(true);
    populateActivityDetail(post, activity);
    post.querySelector(".detail-back").addEventListener("click", () => {
      detail.hidden = true;
      detail.replaceChildren();
      list.hidden = false;
      trigger.focus({ preventScroll: true });
      window.scrollTo(0, listScroll);
    });
    detail.replaceChildren(post);
    list.hidden = true;
    detail.hidden = false;
    post.querySelector("h2").focus({ preventScroll: true });
    window.scrollTo(0, 0);
  }

  function showMessage(message) {
    emptyMessage.hidden = !message;
    if (message) emptyMessage.textContent = message;
  }

  function renderCards(activities) {
    const orderedActivities = activities
      .map((activity) => ({ activity, date: getActivityDate(activity) }))
      .sort((a, b) => a.date && b.date ? a.date.localeCompare(b.date) : Number(!a.date) - Number(!b.date));
    cardsContainer.replaceChildren(...orderedActivities.map(({ activity }) => {
      const trigger = template.content.firstElementChild.cloneNode(true);
      const cover = trigger.querySelector(".activity-cover");
      const title = trigger.querySelector(".activity-cover-title");
      const [coverUrl] = getActivityImages(activity);
      title.textContent = activity.title;
      if (coverUrl) {
        trigger.setAttribute("aria-label", activity.title);
        cover.addEventListener("error", () => {
          cover.hidden = true;
          title.hidden = false;
        }, { once: true });
        cover.src = coverUrl;
        cover.hidden = false;
        title.hidden = true;
      }
      trigger.addEventListener("click", () => openDetail(activity, trigger));
      return trigger;
    }));
  }

  function showArchive(message) {
    renderCards(archivedActivities);
    showMessage(archivedActivities.length ? "" : message);
  }

  async function showSelectedYear() {
    const request = ++latestRequest;
    const year = yearSelect.value;
    cardsContainer.replaceChildren();
    showMessage("활동 기록을 불러오는 중이에요.");
    try {
      const activities = await fetchActivities(`/api/activities?year=${encodeURIComponent(year)}`);
      if (request !== latestRequest) return;
      if (year === archiveYear && !activities.length) {
        showArchive("이 연도에는 등록된 활동이 없어요.");
        return;
      }
      const showWelcome = year === archiveYear && freshmanWelcomeActivity &&
        !activities.some(({ id }) => id === freshmanWelcomeActivity.id);
      renderCards(showWelcome ? [freshmanWelcomeActivity, ...activities] : activities);
      showMessage(activities.length ? "" : "이 연도에는 등록된 활동이 없어요.");
    } catch {
      if (request !== latestRequest) return;
      const message = "활동 기록을 불러오지 못했어요.";
      if (year === archiveYear) showArchive(message);
      else showMessage(message);
    }
  }

  yearFilter.hidden = true;
  showMessage("활동 연도를 불러오는 중이에요.");
  try {
    const storedYears = await fetchActivities("/api/activities/years");
    const years = [...new Set([archiveYear, ...storedYears.map(String)])].sort().reverse();

    yearSelect.replaceChildren(...years.map((year) => new Option(`${year}년`, year)));
    yearSelect.value = String(years[0]);
    yearSelect.addEventListener("change", showSelectedYear);
    yearFilter.hidden = false;
    await showSelectedYear();
  } catch {
    yearSelect.replaceChildren(new Option(`${archiveYear}년`, archiveYear));
    yearFilter.hidden = false;
    showArchive("활동 기록을 불러오지 못했어요.");
  }
}

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", initActivityPage, { once: true });
} else {
  void initActivityPage();
}
