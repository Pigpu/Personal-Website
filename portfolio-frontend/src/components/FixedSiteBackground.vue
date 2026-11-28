<script setup lang="ts">
withDefaults(defineProps<{ watermark?: string }>(), {
  watermark: 'SHIMIZU KAEDE',
})
</script>

<template>
  <div class="fixed-site-background" aria-hidden="true">
    <div class="site-sunbeams">
      <span class="site-beam site-beam--a"></span>
      <span class="site-beam site-beam--b"></span>
    </div>
    <div class="site-shards">
      <span class="site-shard site-shard--1"></span>
      <span class="site-shard site-shard--2"></span>
      <span class="site-shard site-shard--3"></span>
      <span class="site-shard site-shard--4"></span>
    </div>
    <div class="site-diagonal-plane"></div>
    <div v-if="watermark" class="site-watermark">{{ watermark }}</div>
  </div>
</template>

<style scoped>
.fixed-site-background {
  position: fixed;
  inset: var(--site-topbar-height) 0 0 var(--site-sidebar-width);
  z-index: -1;
  overflow: hidden;
  pointer-events: none;
  background:
    radial-gradient(ellipse 70% 56% at 88% 8%, rgb(30 98 218 / 34%) 0%, rgb(14 44 112 / 18%) 40%, transparent 72%),
    radial-gradient(ellipse 50% 46% at 12% 92%, rgb(16 62 158 / 22%) 0%, transparent 66%),
    linear-gradient(142deg, #061028 0%, #0a1d4b 50%, #071538 100%);
}

.site-sunbeams {
  position: absolute;
  inset: -12% -6% auto 32%;
  height: 68svh;
  mask-image: linear-gradient(170deg, #000 16%, rgb(0 0 0 / 48%) 54%, transparent 92%);
}

.site-beam {
  position: absolute;
  top: -10%;
  height: 120%;
  transform-origin: top center;
  background: linear-gradient(180deg, rgb(125 236 255 / 17%) 0%, rgb(61 178 255 / 7%) 46%, transparent 100%);
  filter: blur(2px);
}

.site-beam--a {
  right: 14%;
  width: 20%;
  transform: rotate(22deg);
  clip-path: polygon(18% 0, 82% 0, 100% 100%, 0 100%);
}

.site-beam--b {
  right: 35%;
  width: 12%;
  transform: rotate(25deg);
  opacity: 0.65;
  clip-path: polygon(24% 0, 76% 0, 100% 100%, 0 100%);
}

.site-shards {
  position: absolute;
  inset: 0;
}

.site-shard {
  position: absolute;
  animation: p3-bg-shard var(--dur) var(--delay) ease-in-out infinite alternate;
}

.site-shard--1 {
  --dx: 10px; --dy: 14px; --rot: -3deg; --dur: 8.2s; --delay: -2s; --lo: .22; --hi: .42;
  top: 5%; right: 6%; width: 24vw; height: 12vh;
  background: linear-gradient(148deg, rgb(176 247 255 / 58%) 0%, rgb(61 205 255 / 24%) 44%, transparent 86%);
  clip-path: polygon(0 82%, 78% 0, 100% 24%);
}

.site-shard--2 {
  --dx: -12px; --dy: 16px; --rot: 3deg; --dur: 9.6s; --delay: -5s; --lo: .16; --hi: .34;
  top: 19%; right: 18%; width: 18vw; height: 9vh;
  background: linear-gradient(155deg, rgb(142 239 255 / 44%) 10%, rgb(43 136 245 / 20%) 56%, transparent 92%);
  clip-path: polygon(8% 36%, 100% 0, 74% 95%);
}

.site-shard--3 {
  --dx: 8px; --dy: -10px; --rot: -4deg; --dur: 10.4s; --delay: -3.5s; --lo: .14; --hi: .3;
  top: 34%; right: 3%; width: 16vw; height: 10vh;
  background: linear-gradient(135deg, rgb(92 214 255 / 34%) 5%, rgb(30 98 220 / 20%) 52%, transparent 90%);
  clip-path: polygon(0 100%, 84% 0, 100% 22%);
}

.site-shard--4 {
  --dx: -8px; --dy: -10px; --rot: 3deg; --dur: 9.8s; --delay: -4.2s; --lo: .12; --hi: .24;
  bottom: 14%; left: 3%; width: 13vw; height: 8vh;
  background: linear-gradient(145deg, rgb(61 229 255 / 26%) 0%, transparent 88%);
  clip-path: polygon(0 100%, 72% 0, 100% 42%);
}

@keyframes p3-bg-shard {
  from { opacity: var(--lo); transform: translate(0, 0) rotate(0deg); }
  to { opacity: var(--hi); transform: translate(var(--dx), var(--dy)) rotate(var(--rot)); }
}

.site-diagonal-plane {
  position: absolute;
  right: -6%;
  bottom: -14%;
  width: 66%;
  height: 50%;
  background: linear-gradient(155deg, rgb(14 42 108 / 42%) 0%, rgb(6 17 44 / 68%) 100%);
  clip-path: polygon(22% 0, 100% 18%, 100% 100%, 0 100%);
  border-top: 1px solid rgb(61 229 255 / 16%);
}

.site-watermark {
  position: absolute;
  right: -2%;
  bottom: 3%;
  font-family: var(--font-display);
  font-size: clamp(6.5rem, 15vw, 14rem);
  font-weight: 900;
  font-style: italic;
  line-height: 0.85;
  letter-spacing: -0.02em;
  color: rgb(168 242 255 / 3.2%);
  transform: rotate(-5.5deg);
  white-space: nowrap;
  user-select: none;
}

@media (max-width: 640px) {
  .site-watermark { font-size: 4.8rem; }
}

@media (prefers-reduced-motion: reduce) {
  .site-shard { animation: none; opacity: var(--hi); }
}
</style>
