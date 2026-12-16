/** @type {import('next').NextConfig} */

// URL interna del backend a la que el proxy same-origin reenvía /api/v1.
// El proxy permite que la cookie httpOnly del backend se almacene y reenvíe
// bajo el mismo origen del frontend (mismo dominio => sin problemas de CORS/cookies).
const BACKEND_URL = process.env.BACKEND_INTERNAL_URL || 'http://localhost:8080';

const nextConfig = {
  output: 'standalone',
  async rewrites() {
    return [
      {
        source: '/api/v1/:path*',
        destination: `${BACKEND_URL}/api/v1/:path*`,
      },
    ];
  },
  // El build valida los tipos de forma estricta. Next 16 ya no corre ESLint en el build:
  // el lint lo corre `npm run lint` (y el CI) aparte.
  typescript: {
    ignoreBuildErrors: false,
  },
};

export default nextConfig;
