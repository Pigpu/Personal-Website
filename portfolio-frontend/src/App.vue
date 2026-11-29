<script setup lang="ts">
import { useRoute } from 'vue-router'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import Navbar from './components/Navbar.vue'
const route = useRoute()
const usesLegacyLayout = computed(() => !['/', '/career', '/articles', '/editor', '/projects', '/guestbook', '/about', '/login', '/profile', '/premium-admin'].includes(route.path) && !route.path.startsWith('/article/') && !route.path.startsWith('/projects/') && !route.path.startsWith('/exclusive-player/'))
const { locale } = useI18n()
const skipLabels: Record<string, string> = { zh: '跳至正文', en: 'Skip to content', ja: '本文へ移動' }
</script>

<template>
  <div class="site-shell" :class="{ 'site-shell--legacy': usesLegacyLayout }">
    <a class="skip-link" href="#main-content">{{ skipLabels[locale] }}</a>
    <Navbar />

    <main id="main-content" :class="{ 'site-main--legacy': usesLegacyLayout }" tabindex="-1">
      <router-view v-slot="{ Component }">
        <transition name="page-fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </main>
  </div>
</template>

<style>
.site-shell { min-height: 100svh; background: linear-gradient(142deg, #061028 0%, #0a1d4b 50%, #071538 100%); background-attachment: fixed; color: var(--site-ink); font-family: var(--font-sans); }
.site-shell > main { min-height: calc(100svh - var(--site-topbar-height)); min-width: 0; margin-inline-start: var(--site-sidebar-width); scroll-margin-top: calc(var(--site-topbar-height) + var(--site-hud-clearance)); }
/* Keep existing pages legible until their individual visual refresh. */
.site-shell--legacy { background: #0b1936; color: #f1f5f9; }
.site-main--legacy { padding: calc(var(--site-hud-clearance) + 24px) 16px 48px; }
.skip-link { position: fixed; left: 16px; top: -100px; z-index: 200; padding: 12px 20px; background: var(--p3-paper); color: var(--p3-ink); font-weight: 700; }
.skip-link:focus { top: 12px; }
/* Keep route transition transform-free so position:fixed page backgrounds never re-anchor to <main> mid-transition. */
.page-fade-enter-active, .page-fade-leave-active { transition: opacity .16s ease; }
.page-fade-enter-from, .page-fade-leave-to { opacity: 0; }
</style>
