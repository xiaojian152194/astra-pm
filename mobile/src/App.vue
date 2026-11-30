<script setup lang="ts">
import zhCN from '@antdv-next/mobile/locale/zh_CN'
</script>

<template>
  <am-config-provider
    :locale="zhCN"
    :theme="{
      token: {
        colorPrimary: '#4F46E5',
        borderRadius: 10,
        fontFamily:
          '-apple-system, BlinkMacSystemFont, \'PingFang SC\', \'Microsoft YaHei\', sans-serif',
      },
    }"
  >
    <router-view />
  </am-config-provider>
</template>
