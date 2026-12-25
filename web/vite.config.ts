import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 产物直接落到 Android 的 assets，壳工程用 file:///android_asset/ui/index.html 加载
export default defineConfig({
  base: './',
  plugins: [react()],
  build: {
    outDir: '../app/src/main/assets/ui',
    emptyOutDir: true,
  },
});
