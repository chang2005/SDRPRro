// 设计令牌单一来源：原生侧见 app/src/main/java/com/sdrpro/ui/theme/Tokens.kt
export type Palette = Record<
  'bg0' | 'bg1' | 'bg2' | 'glass' | 'glass2' | 'line' | 'line2' |
  'text' | 'dim' | 'dimmer' | 'pri' | 'pri2' | 'ok' | 'warn' | 'danger' |
  'spec' | 'spec2',
  string
>;

export const dark: Palette = {
  bg0: '#06080E', bg1: '#0A0E1A', bg2: '#111A2E',
  glass: 'rgba(255,255,255,0.065)', glass2: 'rgba(255,255,255,0.105)',
  line: 'rgba(255,255,255,0.115)', line2: 'rgba(255,255,255,0.22)',
  text: '#F2F5FB', dim: '#98A5BA', dimmer: '#63708A',
  pri: '#7E9DFF', pri2: '#A78BFA',
  ok: '#4ADE80', warn: '#FBBF24', danger: '#FB7185',
  spec: '#8FC2FF', spec2: '#C0A6FF',
};

export const light: Palette = {
  bg0: '#EDF1F9', bg1: '#F7F9FD', bg2: '#E3EAF7',
  glass: 'rgba(255,255,255,0.52)', glass2: 'rgba(255,255,255,0.74)',
  line: 'rgba(16,28,52,0.10)', line2: 'rgba(16,28,52,0.20)',
  text: '#0E1524', dim: '#525E76', dimmer: '#7A8698',
  pri: '#4C63F0', pri2: '#8B5CF6',
  ok: '#12A150', warn: '#C2740A', danger: '#DC2749',
  spec: '#2C63EF', spec2: '#7C3AED',
};

export const glassStyle = {
  backdropFilter: 'blur(30px) saturate(180%)',
  WebkitBackdropFilter: 'blur(30px) saturate(180%)',
};
