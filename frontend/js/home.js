const status = document.querySelector("#recent-activity-status");
const list = document.querySelector("#recent-activity-list");
const template = document.querySelector("#recent-activity-template");
const previewCount = 3;
const dateFormat = new Intl.DateTimeFormat("ko-KR", { dateStyle: "long", timeZone: "UTC" });

async function fetchList(path, signal) {
  const response = await fetch(path, { signal });
  if (!response.ok) throw new Error(`Activity API returned ${response.status}`);
  const items = await response.json();
  if (!Array.isArray(items)) throw new Error("Invalid activity response");
  return items;
}

function createPreview(activity) {
  const card = template.content.firstElementChild.cloneNode(true);
  const date = card.querySelector("time");
  date.dateTime = activity.activityDate;
  date.textContent = dateFormat.format(new Date(activity.activityDate));
  card.querySelector("h3").textContent = activity.title;

  const caption = card.querySelector("p");
  caption.textContent = activity.content ?? "";
  caption.hidden = !caption.textContent.trim();

  const imageSource = activity.imageUrls?.[0] || activity.imageUrl;
  const imageUrl = imageSource && URL.parse(imageSource, document.baseURI);
  if (imageUrl && ["http:", "https:"].includes(imageUrl.protocol)) {
    const image = card.querySelector("img");
    image.addEventListener("error", () => { image.hidden = true; }, { once: true });
    image.src = imageUrl.href;
    image.hidden = false;
  }
  return card;
}

async function loadRecentActivities() {
  status.textContent = "최근 활동을 불러오는 중이에요.";
  const signal = AbortSignal.timeout(8_000);

  try {
    const years = await fetchList("/api/activities/years", signal);
    const recent = [];
    for (const year of [...new Set(years.map(Number))].sort((a, b) => b - a)) {
      const activities = await fetchList(`/api/activities?year=${year}`, signal);
      const dated = activities.filter((activity) => activity?.title && Number.isFinite(Date.parse(activity.activityDate)));
      dated.sort((a, b) => b.activityDate.localeCompare(a.activityDate));
      recent.push(...dated.slice(0, previewCount - recent.length));
      if (recent.length === previewCount) break;
    }

    if (!recent.length) {
      status.textContent = "아직 등록된 활동이 없어요.";
      return;
    }

    list.replaceChildren(...recent.map(createPreview));
    list.hidden = false;
    status.textContent = "";
    status.hidden = true;
  } catch {
    status.textContent = "지금은 최근 활동을 불러올 수 없어요. 잠시 후 다시 확인해 주세요.";
  }
}

void loadRecentActivities();
