import React, { useMemo, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Box, CssBaseline, ThemeProvider, Typography, createTheme } from '@mui/material';
import { dark, light, glassStyle, type Palette } from './tokens';

type Mode = 'dark' | 'light';

function buildTheme(mode: Mode) {
  const p: Palette = mode === 'dark' ? dark : light;
  return createTheme({
    palette: {
      mode,
      background: { default: p.bg0, paper: p.bg1 },
      primary: { main: p.pri },
      secondary: { main: p.pri2 },
      text: { primary: p.text, secondary: p.dim },
      error: { main: p.danger },
      warning: { main: p.warn },
      success: { main: p.ok },
    },
    shape: { borderRadius: 20 },
    typography: {
      fontFamily:
        '-apple-system,"SF Pro Text","PingFang SC","Microsoft YaHei",system-ui,sans-serif',
    },
  });
}

function Glass({ palette, children, style }: { palette: Palette; children?: React.ReactNode; style?: React.CSSProperties }) {
  return (
    <Box
      sx={{
        position: 'relative',
        background: `linear-gradient(180deg, ${palette.glass2}, ${palette.glass})`,
        border: `1px solid ${palette.line}`,
        borderRadius: 5,
        boxShadow: '0 24px 60px -24px rgba(0,0,0,.85), inset 0 1px 0 rgba(255,255,255,.28)',
        ...glassStyle,
        ...style,
      }}
    >
      {children}
    </Box>
  );
}

const TABS = ['频谱', '模式', '解码', '设备'] as const;

function App() {
  const [mode, setMode] = useState<Mode>('dark');
  const [tab, setTab] = useState<number>(0);
  const palette = mode === 'dark' ? dark : light;
  const theme = useMemo(() => buildTheme(mode), [mode]);

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <Box
        sx={{
          minHeight: '100vh',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          background: `radial-gradient(900px 620px at 12% -8%, ${palette.pri}33, transparent 62%), ${palette.bg0}`,
          p: 3,
        }}
      >
        <Box sx={{ width: 302, height: 638, borderRadius: '48px', p: '9px', background: 'linear-gradient(150deg,#39445C,#0B1020 42%,#1B2438)' }}>
          <Box
            sx={{
              position: 'relative',
              width: '100%',
              height: '100%',
              borderRadius: '40px',
              overflow: 'hidden',
              background: `linear-gradient(175deg, ${palette.bg2}, ${palette.bg1} 42%, ${palette.bg0})`,
              color: palette.text,
            }}
          >
            <Box sx={{ p: 2 }}>
              <Typography sx={{ fontFamily: 'ui-monospace, Menlo, monospace', fontSize: 23, fontWeight: 600 }}>
                433.920
                <Box component="span" sx={{ fontSize: 10, color: palette.pri, ml: 0.5 }}>
                  MHZ
                </Box>
              </Typography>
              <Typography sx={{ fontSize: 9, color: palette.dim }}>ISM 433 · 200 kHz · OOK</Typography>
            </Box>

            <Glass palette={palette} style={{ margin: '0 16px', padding: 12 }}>
              <Typography sx={{ fontSize: 12, color: palette.dim }}>液态玻璃容器 · Glass panel</Typography>
            </Glass>

            <Glass
              palette={palette}
              style={{ position: 'absolute', left: 12, right: 12, bottom: 12, height: 64, borderRadius: 32, display: 'flex', alignItems: 'center', gap: 2, padding: 7 }}
            >
              {TABS.map((t, i) => (
                <Box
                  key={t}
                  onClick={() => setTab(i)}
                  sx={{
                    flex: 1,
                    height: 50,
                    borderRadius: '25px',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontSize: 8.5,
                    cursor: 'pointer',
                    color: i === tab ? '#fff' : palette.dim,
                    background: i === tab ? `linear-gradient(120deg, ${palette.pri}, ${palette.pri2})` : 'transparent',
                  }}
                >
                  {t}
                </Box>
              ))}
            </Glass>
          </Box>
        </Box>

        <Box sx={{ position: 'fixed', top: 16, right: 16 }}>
          <Glass palette={palette} style={{ padding: '8px 14px', borderRadius: 999, cursor: 'pointer' }}>
            <Typography onClick={() => setMode(mode === 'dark' ? 'light' : 'dark')} sx={{ fontSize: 12, color: palette.dim }}>
              {mode === 'dark' ? '夜间' : '白天'}
            </Typography>
          </Glass>
        </Box>
      </Box>
    </ThemeProvider>
  );
}

createRoot(document.getElementById('root')!).render(<App />);
