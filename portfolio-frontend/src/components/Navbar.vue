<script setup lang="ts">
import { useRoute, useRouter } from "vue-router";
import { ref, onMounted, onUnmounted, computed, watch } from "vue";
import { useI18n } from "vue-i18n";
import axios from "axios";
import { getCountdown, saveCountdown } from '../services/countdown';
import { daysUntil, legacyCountdown } from '../utils/countdown';
import type { Countdown } from '../utils/countdown';

const { t, locale } = useI18n();
const route = useRoute();
const router = useRouter();
const username = ref<string | null>(null);
const showLogoutModal = ref(false);
const showGoodbyeModal = ref(false);
const isAdmin = computed(
  () => localStorage.getItem("user_role") === "ROLE_ADMIN"
);

// ================= 1. 语言与用户逻辑 =================
const changeLang = (lang: "zh" | "en" | "ja") => {
  locale.value = lang;
  localStorage.setItem("site_lang", lang);
  if (languageDropdown.value) languageDropdown.value.open = false;
};

const currentLangLabel = computed(() => {
  if (locale.value === "zh") return "中";
  if (locale.value === "en") return "EN";
  if (locale.value === "ja") return "日";
  return "中";
});

const handleLogout = () => {
  showLogoutModal.value = false;
  showGoodbyeModal.value = true;
  localStorage.removeItem("token");
  localStorage.removeItem("username");
  localStorage.removeItem("user_role");
  username.value = null;
  setTimeout(() => {
    router.push("/").then(() => window.location.reload());
  }, 1500);
};

interface NavCommandItem {
  key: string;
  path: string;
  code: string;
  enSub: string;
  x: string;
  tilt: string;
  tone: string;
}

const navLinks: NavCommandItem[] = [
  { key: "nav.home", path: "/", code: "HOME", enSub: "INDEX", x: "4px", tilt: "-4.6deg", tone: "#97f0ff" },
  { key: "nav.career", path: "/career", code: "CAREER", enSub: "HISTORY", x: "18px", tilt: "-2.2deg", tone: "#e3f9ff" },
  { key: "nav.articles", path: "/articles", code: "LIFE", enSub: "JOURNAL", x: "0px", tilt: "-5deg", tone: "#53d2ff" },
  { key: "nav.projects", path: "/projects", code: "WORKS", enSub: "GALLERY", x: "15px", tilt: "-2deg", tone: "#c2f4ff" },
  { key: "nav.about", path: "/about", code: "ABOUT", enSub: "PROFILE", x: "6px", tilt: "-4deg", tone: "#72deff" },
];

const navSubLabel = (link: NavCommandItem) =>
  locale.value === "en" ? link.enSub : t(link.key);

const isLinkActive = (path: string) => {
  if (path === "/articles") {
    return route.path === "/articles" || route.path.startsWith("/article/") || route.path === "/editor";
  }
  if (path === "/projects" && (route.path === "/premium-admin" || route.path.startsWith("/exclusive-player/"))) return true;
  return route.path === path || (path !== "/" && route.path.startsWith(path + "/"));
};

const hoveredNavPath = ref<string | null>(null);
const focusedNavPath = ref<string | null>(null);
const featuredNavIndex = computed(() => {
  const preview = hoveredNavPath.value ?? focusedNavPath.value;
  return navLinks.findIndex(link => preview ? link.path === preview : isLinkActive(link.path));
});

const activeWatermark = computed(() => {
  const active = navLinks.find(link => isLinkActive(link.path));
  return active ? active.code : "MENU";
});

function isFeatured(index: number) {
  return featuredNavIndex.value === index;
}

function previewPointer(path: string, event: PointerEvent) {
  if (event.pointerType === 'mouse' || event.pointerType === 'pen') hoveredNavPath.value = path;
}

function previewFocus(path: string, event: FocusEvent) {
  if (event.currentTarget instanceof HTMLElement && event.currentTarget.matches(':focus-visible')) {
    hoveredNavPath.value = null;
    focusedNavPath.value = path;
  }
}

// ================= 2. P3R 日历与实时时间逻辑 =================
const currentTime = ref("");
const currentDate = ref("");
const currentMonthDay = ref("");
const currentDayIndex = ref(new Date().getDay());
let timer: number;

const WEEKDAY_LABELS = {
  zh: ["日", "一", "二", "三", "四", "五", "六"],
  ja: ["日", "月", "火", "水", "木", "金", "土"],
  en: ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"],
} as const;

const currentWeekdayLabel = computed(() => {
  const lang = locale.value === "en" ? "en" : locale.value === "ja" ? "ja" : "zh";
  return WEEKDAY_LABELS[lang][currentDayIndex.value] ?? "";
});

const dayKind = computed<"weekday" | "saturday" | "sunday">(() => {
  if (currentDayIndex.value === 0) return "sunday";
  if (currentDayIndex.value === 6) return "saturday";
  return "weekday";
});

const calendarBannerWord = computed(() =>
  dayKind.value === "weekday" ? "WEEKDAY" : "WEEKEND"
);

const updateTime = () => {
  const now = new Date();
  const month = now.getMonth() + 1;
  const day = now.getDate();
  currentDate.value = `${now.getFullYear()}.${String(month).padStart(2, "0")}.${String(day).padStart(2, "0")}`;
  currentMonthDay.value = `${month}/${day}`;
  currentDayIndex.value = now.getDay();
  currentTime.value = now.toLocaleTimeString("zh-CN", {
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  });

  calculateCountdown();
};

const countdown = ref<Countdown | null>(null);
const countdownStatus = ref<'loading' | 'ready' | 'error'>('loading');
const daysLeft = ref<number | null>(null);

const calculateCountdown = () => {
  daysLeft.value = countdown.value ? daysUntil(countdown.value.targetDate) : null;
};

let countdownRequest: Promise<boolean> | null = null;
const loadCountdown = (): Promise<boolean> => {
  if (countdownRequest) return countdownRequest;
  countdownStatus.value = 'loading';
  countdownRequest = (async () => {
    try {
      countdown.value = await getCountdown();
      calculateCountdown();
      countdownStatus.value = 'ready';
      return true;
    } catch {
      countdownStatus.value = 'error';
      return false;
    } finally { countdownRequest = null; }
  })();
  return countdownRequest;
};

const showCountdownModal = ref(false);
const editForm = ref({ event: "", date: "" });
const countdownSaving = ref(false);
const countdownOpening = ref(false);
const countdownError = ref('');
const countdownImported = ref(false);

const openCountdownModal = async () => {
  if (!isAdmin.value || countdownOpening.value) return;
  countdownOpening.value = true;
  countdownError.value = '';
  countdownImported.value = false;
  const loaded = await loadCountdown();
  let initial = countdown.value;
  if (loaded && !initial) {
    try { initial = legacyCountdown(localStorage.getItem('countdown_event'), localStorage.getItem('countdown_date')); }
    catch { /* Browser storage is optional. */ }
    countdownImported.value = !!initial;
  }
  editForm.value = { event: initial?.event ?? '', date: initial?.targetDate ?? '' };
  if (!loaded) countdownError.value = utilityCopy.value.countdownLoadError;
  countdownOpening.value = false;
  showCountdownModal.value = true;
};

const saveCountdownConfig = async () => {
  if (!isAdmin.value || countdownSaving.value || countdownStatus.value !== 'ready') return;
  const event = editForm.value.event.trim();
  if (!event || event.length > 120 || daysUntil(editForm.value.date) === null) {
    countdownError.value = utilityCopy.value.countdownInvalid;
    return;
  }
  countdownSaving.value = true;
  countdownError.value = '';
  try {
    countdown.value = await saveCountdown({ event, targetDate: editForm.value.date });
    calculateCountdown();
    try { localStorage.removeItem('countdown_event'); localStorage.removeItem('countdown_date'); } catch { /* Optional cleanup. */ }
    showCountdownModal.value = false;
  } catch (error) {
    countdownError.value = axios.isAxiosError(error) && [401, 403].includes(error.response?.status ?? 0)
      ? utilityCopy.value.countdownForbidden : utilityCopy.value.countdownSaveError;
  } finally { countdownSaving.value = false; }
};

const closeCountdownModal = () => { if (!countdownSaving.value) showCountdownModal.value = false; };

// ================= 3. 实时天气图形逻辑 =================
type WeatherKind = "sunny" | "partly" | "cloudy" | "fog" | "rain" | "snow" | "storm" | "unknown";

const weatherInfo = ref<{ temp: string; kind: WeatherKind; loading: boolean }>({
  temp: "",
  kind: "partly",
  loading: true,
});

const getWeatherKind = (code: number): WeatherKind => {
  if (code === 0) return "sunny";
  if (code === 1 || code === 2) return "partly";
  if (code === 3) return "cloudy";
  if (code >= 45 && code <= 48) return "fog";
  if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "rain";
  if ((code >= 71 && code <= 77) || (code >= 85 && code <= 86)) return "snow";
  if (code >= 95) return "storm";
  return "partly";
};

const fetchWeather = () => {
  if (navigator && navigator.geolocation) {
    navigator.geolocation.getCurrentPosition(
      async (position) => {
        getWeatherData(position.coords.latitude, position.coords.longitude);
      },
      (error) => {
        console.warn("用户拒绝定位或获取失败，使用默认坐标", error);
        getWeatherData(35.6937, 139.7036);
      }
    );
  } else {
    console.warn("当前环境不支持地理位置 API (可能非 HTTPS)，使用默认坐标");
    getWeatherData(35.6937, 139.7036);
  }
};

const getWeatherData = async (lat: number, lon: number) => {
  try {
    const res = await axios.get(
      `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&current_weather=true`, { timeout: 10000 }
    );
    const current = res.data.current_weather;
    weatherInfo.value = {
      temp: `${Math.round(current.temperature)}°C`,
      kind: getWeatherKind(current.weathercode),
      loading: false,
    };
  } catch (error) {
    console.error("获取天气请求失败", error);
    weatherInfo.value.kind = "unknown";
    weatherInfo.value.loading = false;
  }
};

const languageDropdown = ref<HTMLDetailsElement | null>(null);
const logoutDialog = ref<HTMLDialogElement | null>(null);
const goodbyeDialog = ref<HTMLDialogElement | null>(null);
const countdownDialog = ref<HTMLDialogElement | null>(null);
const utilityCopy = computed(() => {
  const labels = {
    zh: { language: '切换语言', weather: '当地天气', loading: '加载中', unavailable: '暂无天气', countdown: '倒数日设置', event: '事件名称', date: '目标日期', save: '保存配置', cancel: '取消', navigation: '主导航', countdownEmpty: '设置倒计时', countdownLoading: '加载中', countdownUnavailable: '倒计时暂不可用', countdownLoadError: '无法读取共享配置，请关闭窗口后重试。', countdownSaveError: '保存失败，请重试。你的修改仍保留在窗口中。', countdownForbidden: '请重新使用管理员账号登录后再保存。', countdownInvalid: '请填写事件名称（最多120字）和有效的目标日期。', countdownHint: '保存后对所有访客生效，刷新页面即可看到。每次保存覆盖当前设置。', countdownImported: '已填入此浏览器的旧设置，点击保存后才会同步给所有访客。', saving: '保存中…' },
    en: { language: 'Change language', weather: 'Local weather', loading: 'Loading', unavailable: 'N/A', countdown: 'Countdown settings', event: 'Event name', date: 'Target date', save: 'Save', cancel: 'Cancel', navigation: 'Main navigation', countdownEmpty: 'Set countdown', countdownLoading: 'Loading', countdownUnavailable: 'Unavailable', countdownLoadError: 'Cannot load shared settings. Close this window and try again.', countdownSaveError: 'Save failed. Your changes are still here; please try again.', countdownForbidden: 'Please sign in again with an administrator account.', countdownInvalid: 'Enter an event name (up to 120 characters) and a valid date.', countdownHint: 'Visitors will see your changes after refreshing. Each save replaces the current settings.', countdownImported: 'Your old browser settings are filled in. Save to share them with all visitors.', saving: 'Saving…' },
    ja: { language: '言語を変更', weather: '現地の天気', loading: '読込中', unavailable: '取得不可', countdown: 'カウントダウン設定', event: 'イベント名', date: '目標日', save: '保存', cancel: 'キャンセル', navigation: 'メインナビゲーション', countdownEmpty: 'カウントダウンを設定', countdownLoading: '読込中', countdownUnavailable: '取得不可', countdownLoadError: '共有設定を取得できません。ウィンドウを閉じて再試行してください。', countdownSaveError: '保存できませんでした。入力内容は保持されています。再試行してください。', countdownForbidden: '管理者アカウントで再ログインしてください。', countdownInvalid: 'イベント名（120文字以内）と有効な日付を入力してください。', countdownHint: '保存後、すべての訪問者に共有され、ページの再読み込みで反映されます。保存のたびに現在の設定を上書きします。', countdownImported: 'このブラウザの旧設定を入力しました。保存するとすべての訪問者に共有されます。', saving: '保存中…' },
  };
  return labels[locale.value as keyof typeof labels] || labels.zh;
});

watch(showLogoutModal, open => { if (open) logoutDialog.value?.showModal(); else logoutDialog.value?.close(); });
watch(showGoodbyeModal, open => { if (open) goodbyeDialog.value?.showModal(); else goodbyeDialog.value?.close(); });
watch(showCountdownModal, open => { if (open) countdownDialog.value?.showModal(); else countdownDialog.value?.close(); });
const closeLanguageMenu = (event: Event) => {
  if (languageDropdown.value && !languageDropdown.value.contains(event.target as Node)) languageDropdown.value.open = false;
};
const closeLanguageOnEscape = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && languageDropdown.value?.open) {
    languageDropdown.value.open = false;
    languageDropdown.value.querySelector('summary')?.focus();
  }
};
watch(() => route.fullPath, () => { if (languageDropdown.value) languageDropdown.value.open = false; });

onMounted(() => {
  void loadCountdown();
  document.addEventListener('pointerdown', closeLanguageMenu);
  document.addEventListener('keydown', closeLanguageOnEscape);
  try {
    username.value = localStorage.getItem("username");
    updateTime();
    timer = window.setInterval(updateTime, 1000);
    fetchWeather();
  } catch (err) {
    console.error("Navbar 初始化遇到错误，但已被拦截:", err);
  }
});

onUnmounted(() => {
  clearInterval(timer);
  document.removeEventListener('pointerdown', closeLanguageMenu);
  document.removeEventListener('keydown', closeLanguageOnEscape);
});
</script>

<template>
  <header class="p3-chrome">
    <!-- Desktop Left P3R Command Rail (Brand + Language/Account Controls + Staggered Commands) -->
    <div class="p3-rail">
      <div class="p3-rail-backdrop" aria-hidden="true">
        <svg class="p3-rail-arc" viewBox="0 0 280 900" preserveAspectRatio="none" focusable="false">
          <path class="p3-rail-arc-fill" d="M0 0H262C228 248 232 612 276 900H0Z" />
          <path class="p3-rail-arc-line" d="M262 0C228 248 232 612 276 900" />
          <path class="p3-rail-arc-inner" d="M244 0C210 250 214 612 256 900" />
        </svg>
        <span class="p3-rail-watermark">{{ activeWatermark }}</span>
      </div>

      <div class="rail-header">
        <router-link to="/" class="nav-brand" :aria-label="'Kaede · ' + t('nav.home')">
          <span class="nav-brand-title">KAEDE</span>
          <span class="nav-brand-slash" aria-hidden="true"></span>
        </router-link>

        <div class="rail-controls">
          <details ref="languageDropdown" class="language-menu">
            <summary :aria-label="utilityCopy.language">
              <svg class="language-globe" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
                <circle cx="12" cy="12" r="9" />
                <ellipse cx="12" cy="12" rx="4" ry="9" />
                <path d="M3 12h18" />
              </svg>
              <span class="language-label">{{ currentLangLabel }}</span>
              <svg class="language-chevron" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path d="M2.5 4.25 6 7.75l3.5-3.5" />
              </svg>
            </summary>
            <div class="language-options">
              <button type="button" @click="changeLang('zh')" :aria-pressed="locale === 'zh'">中文<span v-if="locale === 'zh'" aria-hidden="true">✓</span></button>
              <button type="button" @click="changeLang('en')" :aria-pressed="locale === 'en'">English<span v-if="locale === 'en'" aria-hidden="true">✓</span></button>
              <button type="button" @click="changeLang('ja')" :aria-pressed="locale === 'ja'">日本語<span v-if="locale === 'ja'" aria-hidden="true">✓</span></button>
            </div>
          </details>

          <router-link v-if="!username" to="/login" class="nav-login">
            <span>{{ t('nav.login') }}</span><span aria-hidden="true">↗</span>
          </router-link>
          <button v-else type="button" class="nav-account" @click="showLogoutModal = true">
            <span class="account-dot" aria-hidden="true"></span>
            <span class="nav-account-name">{{ username }}</span>
          </button>
        </div>
      </div>

      <nav class="nav-links" :aria-label="utilityCopy.navigation" @pointerleave="hoveredNavPath = null">
        <router-link
          v-for="(link, index) in navLinks"
          :key="link.path"
          :to="link.path"
          :aria-current="isLinkActive(link.path) ? 'page' : undefined"
          :aria-label="`${link.code} · ${t(link.key)}`"
          :data-featured="isFeatured(index) ? 'true' : undefined"
          :style="{
            '--item-x': link.x,
            '--item-tilt': link.tilt,
            '--item-tone': link.tone,
          }"
          @pointerenter="previewPointer(link.path, $event)"
          @focus="previewFocus(link.path, $event)"
          @blur="focusedNavPath = null"
          class="nav-command"
        >
          <span class="nav-command-stage">
            <span class="nav-blade nav-blade--pink" aria-hidden="true"></span>
            <span class="nav-blade nav-blade--white" aria-hidden="true"></span>
            <span class="nav-word nav-word--outer" aria-hidden="true">{{ link.code }}</span>
            <span class="nav-blade-mask" aria-hidden="true">
              <span class="nav-word nav-word--vermilion">{{ link.code }}</span>
            </span>
            <span class="nav-sub" aria-hidden="true">
              <span class="nav-sub-dot"></span>
              <span>{{ navSubLabel(link) }}</span>
            </span>
          </span>
        </router-link>
      </nav>
    </div>

    <!-- Floating Top-Right P3R Animated-Wave Calendar / Time / Countdown / Weather HUD -->
    <div class="p3-cal-hud" :data-day-kind="dayKind">
      <!-- Giant dark-indigo WEEKDAY / WEEKEND watermark behind waves -->
      <span class="cal-banner-word" aria-hidden="true">{{ calendarBannerWord }}</span>

      <!-- Animated flowing multi-layer P3R blue/cyan wave ribbons (exact 400/200px periodic paths for seamless loop) -->
      <div class="cal-waves" aria-hidden="true">
        <svg class="cal-wave-track cal-wave-track--deep" viewBox="0 0 800 96" preserveAspectRatio="none" focusable="false">
          <path d="M0,26 C100,4 300,48 400,26 C500,4 700,48 800,26 L800,76 C700,92 500,60 400,76 C300,92 100,60 0,76 Z" />
        </svg>
        <svg class="cal-wave-track cal-wave-track--mid" viewBox="0 0 800 96" preserveAspectRatio="none" focusable="false">
          <path d="M0,34 C100,56 300,10 400,34 C500,56 700,10 800,34 L800,72 C700,54 500,88 400,72 C300,54 100,88 0,72 Z" />
        </svg>
        <svg class="cal-wave-track cal-wave-track--cyan" viewBox="0 0 800 96" preserveAspectRatio="none" focusable="false">
          <path d="M0,24 C50,40 150,8 200,24 C250,40 350,8 400,24 C450,40 550,8 600,24 C650,40 750,8 800,24 L800,46 C750,58 650,34 600,46 C550,58 450,34 400,46 C350,58 250,34 200,46 C150,58 50,34 0,46 Z" />
        </svg>
      </div>

      <div class="cal-foreground">
        <!-- Left Group: Date + Inverted Triangle Weekday + Live Clock -->
        <div class="cal-date-group" :title="currentDate">
          <div class="cal-date-row">
            <span class="cal-monthday">{{ currentMonthDay }}</span>
            <span class="cal-weekday-tri" :class="[`cal-weekday-tri--${dayKind}`, { 'cal-weekday-tri--en': locale === 'en' }]">
              <span class="cal-weekday-shape" aria-hidden="true"></span>
              <span class="cal-weekday-text">{{ currentWeekdayLabel }}</span>
            </span>
          </div>
          <time class="cal-time">{{ currentTime }}</time>
        </div>

        <!-- Middle Group: Event Name (replaces LIMIT) + D-XX (replaces number) -->
        <template v-if="isAdmin || countdown || countdownStatus === 'error'">
          <button
            v-if="isAdmin"
            type="button"
            class="cal-limit cal-limit--interactive"
            @click="openCountdownModal"
            :disabled="countdownOpening"
            :aria-label="utilityCopy.countdown"
          >
            <template v-if="countdownStatus === 'ready' && countdown">
              <span class="cal-limit-event" :title="countdown.event">{{ countdown.event }}</span>
              <strong v-if="daysLeft !== null" class="cal-limit-days">D-{{ daysLeft }}</strong>
            </template>
            <span v-else class="cal-limit-event cal-limit-event--status">{{
              countdownStatus === 'loading'
                ? utilityCopy.countdownLoading
                : countdownStatus === 'error'
                  ? utilityCopy.countdownUnavailable
                  : utilityCopy.countdownEmpty
            }}</span>
          </button>

          <div v-else-if="countdownStatus === 'ready' && countdown" class="cal-limit">
            <span class="cal-limit-event" :title="countdown.event">{{ countdown.event }}</span>
            <strong v-if="daysLeft !== null" class="cal-limit-days">D-{{ daysLeft }}</strong>
          </div>

          <div v-else-if="countdownStatus === 'error'" class="cal-limit">
            <span class="cal-limit-event cal-limit-event--status">{{ utilityCopy.countdownUnavailable }}</span>
          </div>
        </template>

        <!-- Right Emblem: P3R Stylized Weather Graphic (replaces Moon) + Temp -->
        <div
          class="cal-weather"
          :aria-label="weatherInfo.temp ? `${utilityCopy.weather} ${weatherInfo.temp}` : utilityCopy.weather"
          :title="weatherInfo.temp ? `${utilityCopy.weather}: ${weatherInfo.temp}` : (weatherInfo.loading ? utilityCopy.loading : utilityCopy.unavailable)"
        >
          <div class="cal-weather-orb" :class="`cal-weather-orb--${weatherInfo.kind}`" aria-hidden="true">
            <!-- Sunny: Bold P3R Radiant Golden Sun -->
            <svg v-if="weatherInfo.kind === 'sunny'" viewBox="0 0 64 64" focusable="false">
              <g fill="#ffe422" stroke="#081739" stroke-width="1.8" stroke-linejoin="round">
                <polygon points="32,3 36,13 28,13" />
                <polygon points="32,61 36,51 28,51" />
                <polygon points="3,32 13,28 13,36" />
                <polygon points="61,32 51,28 51,36" />
                <polygon points="11,11 20,16 15,21" />
                <polygon points="53,53 44,48 49,43" />
                <polygon points="53,11 49,21 44,16" />
                <polygon points="11,53 15,43 20,48" />
              </g>
              <circle cx="32" cy="32" r="15.5" fill="#ffe628" stroke="#081739" stroke-width="2.4" />
              <path d="M36,19 A13.5,13.5 0 0 1 36,45 A10.5,13.5 0 0 0 36,19 Z" fill="#ffb800" opacity="0.65" />
            </svg>

            <!-- Partly Cloudy: Golden Sun + Crisp P3R Cloud -->
            <svg v-else-if="weatherInfo.kind === 'partly'" viewBox="0 0 64 64" focusable="false">
              <circle cx="40" cy="23" r="12" fill="#ffe422" stroke="#081739" stroke-width="2.2" />
              <g stroke="#ffe422" stroke-width="2.6" stroke-linecap="round">
                <line x1="40" y1="5" x2="40" y2="8.5" />
                <line x1="54" y1="12" x2="51.5" y2="14.5" />
                <line x1="58" y1="24" x2="54.5" y2="24" />
              </g>
              <path d="M16,49 H46 C51.5,49 55,45.2 55,40.4 C55,35.8 51.6,32.2 47,31.8 C45.4,24.8 39.2,20 31.8,20 C23.6,20 17,26.2 16.4,34.2 C11.8,35 8.5,38.8 8.5,43.2 C8.5,46.6 11.7,49 16,49 Z" fill="#f7fbff" stroke="#081739" stroke-width="2.4" stroke-linejoin="round" />
            </svg>

            <!-- Cloudy / Overcast: Layered Ice-White Clouds -->
            <svg v-else-if="weatherInfo.kind === 'cloudy'" viewBox="0 0 64 64" focusable="false">
              <path d="M22,36 H49 C53.5,36 57,32.8 57,28.5 C57,24.4 53.8,21.2 49.6,21 C48.2,15.2 43,11 36.8,11 C29.8,11 24.2,16.4 23.8,23.2 C19.8,23.8 17,27 17,30.8 C17,33.8 19.2,36 22,36 Z" fill="#8adfff" stroke="#081739" stroke-width="2.2" stroke-linejoin="round" />
              <path d="M15,50 H45 C50.5,50 54,46.2 54,41.4 C54,36.8 50.6,33.2 46,32.8 C44.4,26.2 38.5,21.5 31.4,21.5 C23.6,21.5 17.2,27.6 16.6,35.2 C12,36 8.5,39.8 8.5,44.2 C8.5,47.6 11.4,50 15,50 Z" fill="#f7fbff" stroke="#081739" stroke-width="2.4" stroke-linejoin="round" />
            </svg>

            <!-- Fog / Mist: Cloud + Sharp Slanted Cyan Mist Bars -->
            <svg v-else-if="weatherInfo.kind === 'fog'" viewBox="0 0 64 64" focusable="false">
              <path d="M16,36 H47 C51.5,36 55,32.8 55,28.5 C55,24.4 51.8,21.2 47.6,21 C46.2,15.2 41,11 34.8,11 C27.8,11 22.2,16.4 21.8,23.2 C17.8,23.8 14.5,27 14.5,30.8 C14.5,33.8 13.8,36 16,36 Z" fill="#dff6ff" stroke="#081739" stroke-width="2.3" stroke-linejoin="round" />
              <g stroke="#56e7ff" stroke-width="3.6" stroke-linecap="round">
                <line x1="11" y1="43" x2="47" y2="43" />
                <line x1="17" y1="51" x2="53" y2="51" />
                <line x1="13" y1="58" x2="42" y2="58" />
              </g>
            </svg>

            <!-- Rain: Iconic P3R Stylized Umbrella + Slanted Rain Streaks -->
            <svg v-else-if="weatherInfo.kind === 'rain'" viewBox="0 0 64 64" focusable="false">
              <g stroke="#6cf0ff" stroke-width="2.4" stroke-linecap="round">
                <line x1="14" y1="9" x2="10" y2="17" />
                <line x1="27" y1="6" x2="23" y2="14" />
                <line x1="48" y1="8" x2="44" y2="16" />
                <line x1="56" y1="18" x2="52" y2="26" />
              </g>
              <path d="M9,35 C11,20 21,14 32,14 C43,14 53,20 55,35 C49,32 44,32 39.5,35 C35.5,32 28.5,32 24.5,35 C20,32 15,32 9,35 Z" fill="#46dcff" stroke="#081739" stroke-width="2.4" stroke-linejoin="round" />
              <path d="M32,14 C37,19 39.5,26 39.5,35 C35.5,32 28.5,32 24.5,35 C24.5,26 27,19 32,14 Z" fill="#f7fbff" stroke="#081739" stroke-width="2" stroke-linejoin="round" />
              <path d="M32,10 V14 M32,33 V51 C32,55 28.8,57.5 25.5,57.5 C22.5,57.5 20.5,55.5 20.5,53" fill="none" stroke="#f7fbff" stroke-width="3.2" stroke-linecap="round" />
            </svg>

            <!-- Snow: Crisp Geometric Ice Crystal -->
            <svg v-else-if="weatherInfo.kind === 'snow'" viewBox="0 0 64 64" focusable="false">
              <g stroke="#081739" stroke-width="5.5" stroke-linecap="round">
                <line x1="32" y1="8" x2="32" y2="56" />
                <line x1="11" y1="20" x2="53" y2="44" />
                <line x1="53" y1="20" x2="11" y2="44" />
              </g>
              <g stroke="#e8fbff" stroke-width="3" stroke-linecap="round">
                <line x1="32" y1="8" x2="32" y2="56" />
                <line x1="11" y1="20" x2="53" y2="44" />
                <line x1="53" y1="20" x2="11" y2="44" />
                <polyline points="26,14 32,20 38,14" fill="none" />
                <polyline points="26,50 32,44 38,50" fill="none" />
              </g>
              <circle cx="32" cy="32" r="5" fill="#5ce8ff" stroke="#081739" stroke-width="2" />
            </svg>

            <!-- Storm: Dark Cloud + Electric Yellow Lightning Bolt -->
            <svg v-else-if="weatherInfo.kind === 'storm'" viewBox="0 0 64 64" focusable="false">
              <path d="M15,39 H47 C52,39 55.5,35.6 55.5,31 C55.5,26.6 52.2,23.2 47.8,22.8 C46.2,16.4 40.4,11.8 33.4,11.8 C25.6,11.8 19.2,17.8 18.6,25.2 C14,26 10.5,29.6 10.5,33.8 C10.5,37 12.6,39 15,39 Z" fill="#9bdcff" stroke="#081739" stroke-width="2.4" stroke-linejoin="round" />
              <polygon points="35,31 23,47 32,47 28,60 44,41 34,41" fill="#ffe624" stroke="#081739" stroke-width="2.2" stroke-linejoin="round" />
            </svg>

            <!-- Loading / Unknown fallback -->
            <svg v-else viewBox="0 0 64 64" focusable="false">
              <circle cx="32" cy="32" r="18" fill="rgb(13 38 96 / 75%)" stroke="#5ae6ff" stroke-width="2.5" stroke-dasharray="6 5" />
              <circle cx="32" cy="32" r="6" fill="#e8fbff" />
            </svg>
          </div>
          <span v-if="weatherInfo.temp" class="cal-weather-temp">{{ weatherInfo.temp }}</span>
          <span v-else class="cal-weather-temp cal-weather-temp--muted">{{ weatherInfo.loading ? '...' : '—' }}</span>
        </div>
      </div>
    </div>
  </header>

  <Teleport to="body">
    <dialog ref="logoutDialog" class="nav-dialog" aria-labelledby="logout-title" @close="showLogoutModal = false" @click.self="showLogoutModal = false">
      <div class="nav-dialog-content">
        <h2 id="logout-title">{{ t('nav.quit') }}</h2>
        <p>{{ t('nav.quitDesc') }}</p>
        <div class="dialog-actions">
          <button type="button" class="dialog-secondary" @click="showLogoutModal = false">{{ t('nav.back') }}</button>
          <button type="button" class="dialog-primary" @click="handleLogout">{{ t('nav.confirm') }}</button>
        </div>
      </div>
    </dialog>
    <dialog ref="goodbyeDialog" class="nav-dialog" aria-labelledby="goodbye-title" @close="showGoodbyeModal = false">
      <div class="nav-dialog-content">
        <h2 id="goodbye-title">{{ t('nav.quitMes') }}</h2>
        <p>{{ t('nav.quitMes2') }}</p>
      </div>
    </dialog>
    <dialog ref="countdownDialog" class="nav-dialog" aria-labelledby="countdown-title" @close="showCountdownModal = false" @click.self="closeCountdownModal" @cancel.prevent="closeCountdownModal">
      <form class="nav-dialog-content" @submit.prevent="saveCountdownConfig" :aria-busy="countdownSaving">
        <h2 id="countdown-title">{{ utilityCopy.countdown }}</h2>
        <p>{{ countdownImported ? utilityCopy.countdownImported : utilityCopy.countdownHint }}</p>
        <label for="countdown-event">{{ utilityCopy.event }}</label>
        <input id="countdown-event" v-model="editForm.event" maxlength="120" :disabled="countdownSaving || countdownStatus !== 'ready'" required />
        <label for="countdown-date">{{ utilityCopy.date }}</label>
        <input id="countdown-date" type="date" min="0001-01-01" max="9999-12-31" v-model="editForm.date" :disabled="countdownSaving || countdownStatus !== 'ready'" required />
        <p v-if="countdownError" class="countdown-error" role="alert">{{ countdownError }}</p>
        <div class="dialog-actions">
          <button type="button" class="dialog-secondary" :disabled="countdownSaving" @click="closeCountdownModal">{{ utilityCopy.cancel }}</button>
          <button type="submit" class="dialog-primary" :disabled="countdownSaving || countdownStatus !== 'ready'">{{ countdownSaving ? utilityCopy.saving : utilityCopy.save }}</button>
        </div>
      </form>
    </dialog>
  </Teleport>
</template>

<style scoped>
/* =====================================================================
   P3R COMMAND RAIL (DESKTOP LEFT) + BRAND + LANGUAGE/ACCOUNT HEADER
   ===================================================================== */
.p3-chrome {
  position: relative;
  z-index: 60;
}

.p3-rail {
  position: fixed;
  inset: 0 auto 0 0;
  z-index: 55;
  width: var(--site-sidebar-width);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 22px 0 38px;
  overflow: visible;
  pointer-events: none;
}

.p3-rail-backdrop {
  position: absolute;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  pointer-events: auto;
  background: linear-gradient(172deg, #07173b 0%, #050f28 58%, #040b1d 100%);
  clip-path: polygon(0 0, 100% 0, 94% 52%, 100% 100%, 0 100%);
  box-shadow: 10px 0 36px rgb(2 8 24 / 45%);
}

.p3-rail-arc {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.p3-rail-arc-fill {
  fill: rgb(18 52 130 / 26%);
}

.p3-rail-arc-line {
  fill: none;
  stroke: rgb(61 229 255 / 32%);
  stroke-width: 1.8;
}

.p3-rail-arc-inner {
  fill: none;
  stroke: rgb(181 244 255 / 12%);
  stroke-width: 1;
}

.p3-rail-watermark {
  position: absolute;
  left: -14px;
  bottom: 18px;
  font-family: var(--font-display);
  font-size: clamp(4.8rem, 7vw, 6.4rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.85;
  letter-spacing: -0.02em;
  color: rgb(92 201 255 / 6%);
  transform: rotate(-7deg);
  user-select: none;
  white-space: nowrap;
}

.rail-header {
  position: relative;
  z-index: 30;
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-inline: clamp(18px, 1.8vw, 28px) 22px;
  pointer-events: auto;
}

.nav-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  align-self: flex-start;
  padding: 4px 2px;
  color: var(--p3-paper);
  text-decoration: none;
}

.nav-brand-title {
  font-family: var(--font-display);
  font-size: 2rem;
  font-weight: 900;
  font-style: italic;
  line-height: 1;
  letter-spacing: 0.08em;
  transition: color .14s ease;
}

.nav-brand-slash {
  width: 24px;
  height: 8px;
  background: var(--p3-cyan);
  clip-path: polygon(22% 0, 100% 0, 78% 100%, 0 100%);
  transition: transform .16s cubic-bezier(.16, 1.25, .3, 1), background-color .16s ease;
}

.nav-brand:hover .nav-brand-title {
  color: var(--p3-ice);
}

.nav-brand:hover .nav-brand-slash {
  transform: translateX(4px) scaleX(1.18);
  background: var(--p3-vermilion);
}

.rail-controls {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}

/* Language & Account Controls */
.language-menu {
  position: relative;
}

.language-menu summary {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  list-style: none;
  min-height: 32px;
  padding: 0 10px;
  background: rgb(11 31 78 / 78%);
  border: 1px solid rgb(92 201 255 / 30%);
  color: #e4f4ff;
  font-size: 0.74rem;
  font-weight: 600;
  clip-path: polygon(5px 0, 100% 0, calc(100% - 5px) 100%, 0 100%);
  transition: background-color .14s ease, border-color .14s ease, color .14s ease;
}

.language-menu summary::-webkit-details-marker {
  display: none;
}

.language-menu summary:hover {
  background: rgb(20 56 134 / 95%);
  border-color: var(--p3-cyan);
  color: #ffffff;
}

.language-globe {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
  color: var(--p3-cyan);
}

.language-label {
  line-height: 1;
}

.language-chevron {
  width: 11px;
  height: 11px;
  flex-shrink: 0;
  color: var(--p3-ice);
  transition: transform .16s ease;
}

.language-menu[open] .language-chevron {
  transform: rotate(180deg);
}

.language-options {
  position: absolute;
  z-index: 95;
  left: 0;
  top: calc(100% + 6px);
  width: 142px;
  padding: 5px;
  background: #08183b;
  border: 1px solid rgb(92 201 255 / 42%);
  border-top: 3px solid var(--p3-cyan);
  box-shadow: 0 14px 32px rgb(2 8 24 / 68%);
}

.language-options button {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  background: transparent;
  color: #dceeff;
  font-size: 0.79rem;
  text-align: left;
  transition: background-color .12s ease, color .12s ease;
}

.language-options button:hover,
.language-options button[aria-pressed="true"] {
  background: var(--p3-paper);
  color: var(--p3-ink);
  font-weight: 700;
}

.nav-login,
.nav-account {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 32px;
  padding: 0 12px;
  font-size: 0.74rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-decoration: none;
  white-space: nowrap;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
  transition: background-color .14s ease, color .14s ease;
}

.nav-login {
  border: 0;
  background: var(--p3-paper);
  color: var(--p3-ink);
}

.nav-login:hover {
  background: var(--p3-cyan);
  color: var(--p3-ink);
}

.nav-account {
  border: 1px solid rgb(92 201 255 / 38%);
  background: rgb(11 31 78 / 80%);
  color: var(--p3-ice);
}

.nav-account:hover {
  background: var(--p3-paper);
  color: var(--p3-ink);
}

.nav-account-name {
  max-width: 92px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.account-dot {
  width: 6px;
  height: 6px;
  background: var(--p3-cyan);
  transform: rotate(45deg);
  flex-shrink: 0;
}

/* =====================================================================
   P3R STAGGERED COMMAND LIST + RAZOR BLACK/VERMILION TRIANGLE EFFECT
   ===================================================================== */
.nav-links {
  position: relative;
  z-index: 3;
  display: flex;
  flex-direction: column;
  justify-content: center;
  flex: 1;
  gap: 2px;
  padding: 8px 12px 14px 24px;
  overflow: visible;
  pointer-events: none;
}

.nav-command {
  --blade-closed: polygon(34% 52%, 62% 44%, 58% 55%);
  --blade-open: polygon(1% 50%, 100% 0%, 82% 94%);
  --pink-closed: polygon(34% 52%, 62% 44%, 58% 55%);
  --pink-open: polygon(-3% 43%, 104% 7%, 87% 100%);
  --blade-shape: var(--blade-closed);
  --pink-shape: var(--pink-closed);
  --blade-opacity: 0;
  --stage-scale: 1;
  --stage-tilt: var(--item-tilt, -3.5deg);
  --stage-x: var(--item-x, 6px);
  --snap: .14s cubic-bezier(.14, 1.22, .28, 1);

  position: relative;
  z-index: 1;
  display: block;
  padding: 7px 6px 13px;
  text-decoration: none;
  pointer-events: auto;
  overflow: visible;
  transition: z-index 0s;
}

.nav-command[data-featured="true"] {
  --blade-shape: var(--blade-open);
  --pink-shape: var(--pink-open);
  --blade-opacity: 1;
  --stage-scale: 1.22;
  --stage-tilt: -4.2deg;
  --stage-x: 10px;
  z-index: 25;
}

.nav-command:focus-visible {
  outline: 2px solid var(--p3-cyan);
  outline-offset: 2px;
}

.nav-command-stage {
  position: relative;
  display: inline-block;
  transform-origin: 18% 52%;
  transform: translateX(var(--stage-x)) rotate(var(--stage-tilt)) scale(var(--stage-scale));
  transition: transform var(--snap);
}

.nav-blade,
.nav-blade-mask {
  position: absolute;
  inset: -12px -48px -12px -34px;
  pointer-events: none;
  opacity: var(--blade-opacity);
}

.nav-blade--pink {
  z-index: 0;
  background: var(--p3-magenta);
  clip-path: var(--pink-shape);
  transition: clip-path var(--snap), opacity .09s ease-out;
}

.nav-command[data-featured="true"] .nav-blade--pink {
  animation: p3-pink-jitter 1.9s ease-in-out infinite;
}

.nav-blade--white {
  z-index: 1;
  background: var(--p3-paper);
  clip-path: var(--blade-shape);
  transition: clip-path var(--snap), opacity .09s ease-out;
  filter: drop-shadow(0 6px 14px rgb(2 8 28 / 42%));
}

.nav-word {
  display: block;
  font-family: var(--font-display);
  font-size: clamp(2.15rem, 2.75vw, 2.68rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.86;
  letter-spacing: -0.025em;
  text-transform: uppercase;
  white-space: nowrap;
}

.nav-word--outer {
  position: relative;
  z-index: 2;
  color: var(--item-tone, var(--p3-ice));
  text-shadow: 0 3px 12px rgb(2 10 30 / 48%);
  transition: color .08s ease;
}

.nav-command[data-featured="true"] .nav-word--outer {
  color: var(--p3-ink);
  text-shadow: none;
}

.nav-blade-mask {
  z-index: 3;
  clip-path: var(--blade-shape);
  transition: clip-path var(--snap), opacity .09s ease-out;
}

.nav-word--vermilion {
  padding: 12px 48px 12px 34px;
  color: var(--p3-vermilion);
}

.nav-sub {
  position: relative;
  z-index: 4;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 3px;
  margin-left: 4px;
  padding: 1px 7px 2px 6px;
  font-family: var(--font-sans);
  font-size: 0.72rem;
  font-weight: 600;
  letter-spacing: 0.14em;
  color: rgb(195 232 255 / 78%);
  transform: skewX(-10deg);
  transition: background-color .12s ease, color .12s ease, transform var(--snap);
}

.nav-sub-dot {
  width: 5px;
  height: 5px;
  background: transparent;
  border: 1px solid rgb(125 225 255 / 55%);
  transform: rotate(45deg);
  transition: background-color .12s ease, border-color .12s ease;
}

.nav-command[aria-current="page"] .nav-sub-dot {
  background: var(--p3-cyan);
  border-color: var(--p3-cyan);
  box-shadow: 0 0 8px var(--p3-cyan);
}

.nav-command[aria-current="page"]:not([data-featured="true"]) .nav-word--outer {
  color: #ffffff;
  text-shadow: 0 0 18px rgb(61 229 255 / 45%);
}

.nav-command[data-featured="true"] .nav-sub {
  background: var(--p3-ink);
  color: var(--p3-ice);
  transform: skewX(-10deg) translate(4px, 2px);
  box-shadow: 2px 2px 0 var(--p3-cyan);
}

.nav-command[data-featured="true"] .nav-sub-dot {
  background: var(--p3-vermilion);
  border-color: var(--p3-vermilion);
  box-shadow: none;
}

@keyframes p3-pink-jitter {
  0%, 100% { transform: translate(0px, 0px) rotate(0deg); }
  25% { transform: translate(-3px, -2px) rotate(-1.1deg); }
  55% { transform: translate(3px, 2px) rotate(0.9deg); }
  80% { transform: translate(-2px, 1px) rotate(-0.5deg); }
}

/* =====================================================================
   TOP-RIGHT P3R ANIMATED-WAVE CALENDAR / COUNTDOWN / WEATHER HUD
   ===================================================================== */
.p3-cal-hud {
  position: fixed;
  top: 10px;
  right: clamp(16px, 2.4vw, 36px);
  z-index: 65;
  display: inline-flex;
  align-items: center;
  padding: 18px 24px 14px 44px;
  max-width: calc(100vw - var(--site-sidebar-width) - 24px);
  overflow: visible;
  pointer-events: none;
}

/* Giant WEEKDAY / WEEKEND background typography */
.cal-banner-word {
  position: absolute;
  top: -10px;
  right: 6px;
  z-index: 0;
  font-family: var(--font-display);
  font-size: clamp(4.7rem, 6.6vw, 6.2rem);
  font-weight: 900;
  line-height: 0.86;
  letter-spacing: 0.03em;
  color: rgb(30 72 178 / 54%);
  text-shadow: 0 3px 14px rgb(3 10 28 / 40%);
  user-select: none;
  pointer-events: none;
  white-space: nowrap;
}

/* Flowing multi-layer translucent blue/cyan wave ribbons */
.cal-waves {
  position: absolute;
  inset: 8px -10px 4px 0;
  z-index: 1;
  overflow: hidden;
  pointer-events: none;
  mask-image: linear-gradient(90deg, transparent 0%, #000 10%, #000 92%, transparent 100%);
  -webkit-mask-image: linear-gradient(90deg, transparent 0%, #000 10%, #000 92%, transparent 100%);
  filter: drop-shadow(0 8px 20px rgb(4 16 54 / 58%));
}

.cal-wave-track {
  position: absolute;
  top: 0;
  left: 0;
  width: 200%;
  height: 100%;
  will-change: transform;
}

.cal-wave-track--deep {
  fill: rgb(18 68 228 / 78%);
  animation: p3-cal-flow-a 9.5s linear infinite;
}

.cal-wave-track--mid {
  fill: rgb(28 124 248 / 58%);
  animation: p3-cal-flow-b 7.2s linear infinite;
}

.cal-wave-track--cyan {
  fill: rgb(52 216 255 / 48%);
  animation: p3-cal-flow-a 5.6s linear infinite reverse;
}

@keyframes p3-cal-flow-a {
  from { transform: translateX(0); }
  to { transform: translateX(-50%); }
}

@keyframes p3-cal-flow-b {
  from { transform: translateX(-50%); }
  to { transform: translateX(0); }
}

.cal-foreground {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 20px;
  pointer-events: auto;
}

/* Date + Inverted Triangle Weekday + Glowing Cyan Live Clock */
.cal-date-group {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  line-height: 1;
}

.cal-date-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cal-monthday {
  font-family: var(--font-display);
  font-size: clamp(2.85rem, 3.75vw, 3.6rem);
  font-weight: 900;
  line-height: 0.88;
  letter-spacing: -0.02em;
  color: #ffffff;
  font-variant-numeric: tabular-nums;
  text-shadow: 0 4px 12px rgb(4 12 38 / 76%);
}

/* Inverted Triangle Weekday Badge (Weekday=Black, Sat=Cyan, Sun=Red) */
.cal-weekday-tri {
  position: relative;
  display: inline-grid;
  place-items: center;
  width: 50px;
  height: 46px;
  flex-shrink: 0;
  filter: drop-shadow(0 4px 10px rgb(2 9 28 / 58%));
}

.cal-weekday-shape {
  position: absolute;
  inset: 0;
  clip-path: polygon(0 0, 100% 0, 50% 100%);
  background: #060b1d;
}

.cal-weekday-tri--saturday .cal-weekday-shape {
  background: #3fc6f2;
}

.cal-weekday-tri--sunday .cal-weekday-shape {
  background: #e63420;
}

.cal-weekday-text {
  position: relative;
  z-index: 1;
  transform: translateY(-5px);
  color: #ffffff;
  font-family: var(--font-sans);
  font-size: 1.52rem;
  font-weight: 900;
  line-height: 1;
  text-shadow: 0 1px 5px rgb(4 10 28 / 48%);
}

.cal-weekday-tri--en .cal-weekday-text {
  transform: translateY(-7px);
  font-family: var(--font-display);
  font-size: 1.08rem;
  font-weight: 900;
  letter-spacing: 0.02em;
}

/* Live Clock (replaces 放学后 / 夜晚 / 白天) */
.cal-time {
  margin-top: 3px;
  margin-right: 4px;
  font-family: var(--font-display);
  font-size: 1.56rem;
  font-weight: 900;
  letter-spacing: 0.06em;
  font-variant-numeric: tabular-nums;
  color: #62eeff;
  text-shadow:
    -1.8px -1.8px 0 #071b48,
    1.8px -1.8px 0 #071b48,
    -1.8px 1.8px 0 #071b48,
    1.8px 1.8px 0 #071b48,
    0 4px 10px rgb(3 10 34 / 78%);
}

/* Countdown Section (Event replaces LIMIT, D-XX replaces Moon Countdown Number) */
.cal-limit {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  justify-content: center;
  min-width: 0;
  padding: 2px 4px;
  border: 0;
  background: transparent;
  text-align: right;
  line-height: 1;
}

.cal-limit--interactive {
  cursor: pointer;
  transition: transform .14s ease;
}

.cal-limit--interactive:hover {
  transform: translateY(-1px);
}

.cal-limit--interactive:hover .cal-limit-event {
  color: var(--p3-cyan);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.cal-limit-event {
  max-width: min(16vw, 190px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #f4faff;
  font-size: 0.9rem;
  font-weight: 800;
  letter-spacing: 0.1em;
  text-shadow:
    0 1px 0 #071940,
    0 2px 10px rgb(3 10 34 / 88%);
}

.cal-limit-event--status {
  color: #b7dcff;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.cal-limit-days {
  margin-top: 3px;
  font-family: var(--font-display);
  font-size: clamp(2.15rem, 2.95vw, 2.7rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.9;
  letter-spacing: 0.01em;
  font-variant-numeric: tabular-nums;
  color: #ffe824;
  text-shadow:
    -1.8px -1.8px 0 #081942,
    1.8px -1.8px 0 #081942,
    -1.8px 1.8px 0 #081942,
    1.8px 1.8px 0 #081942,
    0 5px 12px rgb(3 10 32 / 76%);
}

/* Weather Emblem (replaces Moon Circle) + Temperature Pill */
.cal-weather {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  flex-shrink: 0;
}

.cal-weather-orb {
  width: 68px;
  height: 68px;
  display: grid;
  place-items: center;
  filter: drop-shadow(0 6px 14px rgb(3 12 36 / 66%));
}

.cal-weather-orb svg {
  width: 100%;
  height: 100%;
  display: block;
}

.cal-weather-temp {
  margin-top: -6px;
  padding: 1px 9px;
  background: rgb(6 17 44 / 90%);
  border: 1px solid rgb(92 201 255 / 48%);
  color: #eef9ff;
  font-family: var(--font-display);
  font-size: 0.98rem;
  font-weight: 800;
  line-height: 1.15;
  letter-spacing: 0.04em;
  font-variant-numeric: tabular-nums;
  transform: skewX(-10deg);
}

.cal-weather-temp--muted {
  color: #9ec0e8;
}

/* =====================================================================
   P3R DIALOGS (LOGOUT / GOODBYE / COUNTDOWN)
   ===================================================================== */
.nav-dialog {
  --site-focus: var(--p3-cyan);
  margin: auto;
  padding: 0;
  width: min(410px, calc(100% - 36px));
  border: 1px solid rgb(92 201 255 / 38%);
  border-block-start: 4px solid var(--p3-cyan);
  color: var(--p3-ink);
  background: var(--p3-paper);
  font-family: var(--font-sans);
  box-shadow: 0 22px 54px rgb(2 8 24 / 62%);
}

.nav-dialog::backdrop {
  background: rgb(4 11 29 / 72%);
  backdrop-filter: blur(4px);
}

.nav-dialog-content {
  padding: 28px 30px;
}

.nav-dialog h2 {
  font-size: 20px;
  font-weight: 700;
  margin: 0 0 14px;
  color: #09183a;
}

.nav-dialog p {
  font-size: 14px;
  line-height: 1.8;
  color: #3c5474;
}

.nav-dialog label {
  display: block;
  font-size: 12px;
  font-weight: 600;
  color: #1c355c;
  margin: 16px 0 7px;
}

.nav-dialog input {
  display: block;
  width: 100%;
  background: #ffffff;
  border: 1px solid #96b4d9;
  padding: 10px 12px;
  color: var(--p3-ink);
}

.nav-dialog :disabled {
  cursor: default;
  opacity: .55;
}

.nav-dialog .countdown-error {
  color: #b71c1c;
}

.dialog-actions {
  display: flex;
  gap: 10px;
  margin-top: 24px;
  justify-content: flex-end;
}

.dialog-actions button {
  padding: 9px 18px;
  font-size: 13px;
  font-weight: 700;
  clip-path: polygon(6px 0, 100% 0, calc(100% - 6px) 100%, 0 100%);
}

.dialog-primary {
  background: #0e2c72;
  color: #ffffff;
  border: 0;
}

.dialog-primary:hover {
  background: #1745ad;
}

.dialog-secondary {
  background: transparent;
  color: #162c52;
  border: 1px solid #86a4c9;
}

/* =====================================================================
   MOBILE & TABLET RESPONSIVE CHROME (<= 900px)
   ===================================================================== */
@media (max-width: 900px) {
  .p3-chrome {
    position: sticky;
    top: 0;
    z-index: 65;
    display: flex;
    flex-direction: column;
    background: linear-gradient(170deg, #08193d 0%, #050f27 100%);
    border-bottom: 1px solid rgb(92 201 255 / 26%);
    box-shadow: 0 8px 24px rgb(2 8 24 / 45%);
  }

  .p3-rail {
    position: static;
    width: 100%;
    padding: 0;
    pointer-events: auto;
  }

  .p3-rail-backdrop {
    display: none;
  }

  .rail-header {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 8px 12px 4px;
  }

  .nav-brand {
    padding: 2px 0;
  }

  .nav-brand-title {
    font-size: 1.48rem;
  }

  .nav-brand-slash {
    width: 16px;
    height: 6px;
  }

  .rail-controls {
    flex-wrap: nowrap;
    gap: 6px;
  }

  .language-menu summary,
  .nav-login,
  .nav-account {
    min-height: 30px;
    padding: 0 9px;
    font-size: 0.72rem;
  }

  .language-options {
    left: auto;
    right: 0;
  }

  .nav-account-name {
    max-width: 78px;
  }

  .nav-links {
    flex-direction: row;
    justify-content: flex-start;
    align-items: center;
    gap: 2px;
    padding: 2px 10px 6px;
    overflow-x: auto;
    overflow-y: hidden;
    scrollbar-width: none;
    pointer-events: auto;
  }

  .nav-links::-webkit-scrollbar {
    display: none;
  }

  .nav-command {
    flex: 1 0 auto;
    padding: 6px 12px 6px;
    text-align: center;
    --stage-x: 0px;
    --stage-tilt: -2deg;
  }

  .nav-command[data-featured="true"] {
    --stage-scale: 1.07;
    --stage-tilt: -2.5deg;
    --stage-x: 0px;
  }

  .nav-command-stage {
    transform-origin: center;
  }

  .nav-blade,
  .nav-blade-mask {
    inset: -4px -14px -4px -12px;
  }

  .nav-word {
    font-size: 1.24rem;
  }

  .nav-word--vermilion {
    padding: 4px 14px 4px 12px;
  }

  .nav-sub {
    display: flex;
    justify-content: center;
    margin: 2px auto 0;
    padding: 0 4px;
    font-size: 0.62rem;
    letter-spacing: 0.06em;
  }

  .nav-sub-dot {
    display: none;
  }

  .nav-command[data-featured="true"] .nav-sub {
    transform: skewX(-10deg);
    box-shadow: none;
  }

  /* Compact Mobile P3R Wave Calendar Strip */
  .p3-cal-hud {
    position: relative;
    top: auto;
    right: auto;
    width: 100%;
    max-width: none;
    justify-content: space-between;
    padding: 5px 12px 6px;
    border-top: 1px solid rgb(92 201 255 / 16%);
    background: rgb(4 11 29 / 72%);
    overflow: hidden;
    pointer-events: auto;
  }

  .cal-banner-word {
    top: -4px;
    right: 6px;
    font-size: 2.3rem;
    opacity: 0.55;
  }

  .cal-waves {
    inset: 0;
    mask-image: none;
    -webkit-mask-image: none;
    opacity: 0.72;
  }

  .cal-foreground {
    width: 100%;
    justify-content: space-between;
    gap: 10px;
  }

  .cal-date-group {
    flex-direction: row;
    align-items: center;
    gap: 8px;
  }

  .cal-monthday {
    font-size: 1.38rem;
  }

  .cal-weekday-tri {
    width: 24px;
    height: 22px;
  }

  .cal-weekday-text {
    font-size: 0.76rem;
    transform: translateY(-2px);
  }

  .cal-weekday-tri--en .cal-weekday-text {
    font-size: 0.56rem;
    transform: translateY(-3px);
  }

  .cal-time {
    margin: 0;
    font-size: 0.92rem;
  }

  .cal-limit {
    flex-direction: row;
    align-items: center;
    gap: 6px;
  }

  .cal-limit-event {
    max-width: min(26vw, 110px);
    font-size: 0.68rem;
  }

  .cal-limit-days {
    margin-top: 0;
    font-size: 1.05rem;
  }

  .cal-weather {
    flex-direction: row;
    gap: 4px;
  }

  .cal-weather-orb {
    width: 28px;
    height: 28px;
  }

  .cal-weather-temp {
    margin-top: 0;
    font-size: 0.72rem;
    padding: 0 5px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .nav-command[data-featured="true"] .nav-blade--pink,
  .cal-wave-track {
    animation: none;
  }
}
</style>
