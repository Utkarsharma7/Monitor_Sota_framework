/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        sump: {
          green: '#00c853',
          blue: '#2979ff',
          purple: '#7c4dff',
          orange: '#ff6d00',
          bg: '#0f0f0f',
          surface: '#1a1a1a',
          border: '#333333',
        },
      },
      fontFamily: {
        mono: ['"SF Mono"', '"Fira Code"', '"JetBrains Mono"', 'monospace'],
      },
    },
  },
  plugins: [],
};
