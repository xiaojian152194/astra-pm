<script setup lang="ts">
import zhCN from 'antdv-next/locale/zh_CN'
import type { ThemeConfig } from 'antdv-next'

const theme: ThemeConfig = {
  token: {
    colorPrimary: '#4F46E5',
    colorInfo: '#4F46E5',
    borderRadius: 8,
    borderRadiusLG: 12,
    colorBgLayout: '#F5F6FA',
    colorTextBase: '#0F172A',
    colorBorderSecondary: '#E7E9F0',
    fontFamily:
      "'Inter', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Helvetica Neue', Arial, sans-serif",
    fontSize: 14,
    controlHeight: 36,
  },
}
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="theme">
    <router-view />
  </a-config-provider>
</template>
