import type { Config } from "tailwindcss";

const config: Config = {
  content: ["./src/**/*.{js,ts,jsx,tsx,mdx}"],
  theme: {
    extend: {
      colors: {
        navy: "#123247",
        ivory: "#FAF7F2",
        forest: "#14633E",
        amberWarm: "#A8440B",
      },
    },
  },
  plugins: [],
};

export default config;
