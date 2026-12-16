// Configuración plana de ESLint 9 (Next 16 ya no admite .eslintrc ni `next lint`).
import nextCoreWebVitals from "eslint-config-next/core-web-vitals";
import nextTypescript from "eslint-config-next/typescript";

const config = [
    {
        ignores: [".next/**", "out/**", "build/**", "node_modules/**", "next-env.d.ts", "scripts/**", "*.config.js", "*.config.mjs"],
    },
    ...nextCoreWebVitals,
    ...nextTypescript,
    {
        rules: {
            "@typescript-eslint/no-explicit-any": "warn",
        },
    },
    {
        files: ["src/types/vitest-chai-global.d.ts"],
        rules: { "@typescript-eslint/triple-slash-reference": "off" },
    },
];

export default config;
