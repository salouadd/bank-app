/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      // Identité Tadbir (page d'accueil publique). « blanc » existe parce que index.css réécrit
      // la classe bg-white selon le thème : bg-blanc reste blanc dans tous les cas.
      colors: {
        ink: { DEFAULT: '#1B1612', muted: '#4A4036' },
        terre: { DEFAULT: '#B54A1E', clair: '#E8703F' },
        sable: { DEFAULT: '#F3EEE6', 2: '#EAE3D8' },
        nuit: '#15110D',
        line: '#CBBFAE',
        blanc: '#FFFFFF',
      },
      // Polices hébergées par l'app (@fontsource-variable), importées dans src/main.tsx
      fontFamily: {
        titre: ['"Bricolage Grotesque Variable"', 'ui-sans-serif', 'system-ui', 'sans-serif'],
        texte: ['"Geist Variable"', 'ui-sans-serif', 'system-ui', 'sans-serif'],
      },
      letterSpacing: {
        titre: '-0.04em',
      },
      keyframes: {
        defile: {
          from: { transform: 'translateX(0)' },
          to: { transform: 'translateX(-50%)' },
        },
      },
      animation: {
        defile: 'defile 40s linear infinite',
      },
      transitionTimingFunction: {
        carrousel: 'cubic-bezier(.65,0,.35,1)',
        reveal: 'cubic-bezier(.2,.7,.2,1)',
      },
    },
  },
  plugins: [],
}
