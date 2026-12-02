<template>
  <p class="ds-callout" :class="`ds-callout--${tone}`">
    <img class="ds-callout__icon" :src="icons[tone]" alt="" width="16" height="16" />
    <span class="ds-callout__text"><slot /></span>
  </p>
</template>

<script setup lang="ts">
import alertOctagon from '@/assets/alert-octagon.svg';
import alertTriangle from '@/assets/alert-triangle.svg';
import info from '@/assets/info.svg';

defineProps<{ tone: 'info' | 'warning' | 'error' }>();

const icons = { info, warning: alertTriangle, error: alertOctagon };
</script>

<style scoped>
.ds-callout {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin: 0;
  padding: 8px;
  font-size: 14px;
  line-height: 16px;
  border: 1px solid;
  border-radius: 8px;
}

.ds-callout__icon {
  flex: none;
  display: block;
}

.ds-callout__text {
  flex: 1 0 0;
  min-width: 1px;
  overflow-wrap: break-word;
}

.ds-callout--info {
  color: #2a3f72;
  background: #e2ecff;
  border-color: #b1c9f5;
}

.ds-callout--warning {
  color: #aa642b;
  background: #fff5ed;
  border-color: #e6cbb5;
}

.ds-callout--error {
  color: #9c3333;
  background: #ffe2e2;
  border-color: #e8a6a6;
}
</style>
