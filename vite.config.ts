import { resolve } from 'node:path'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

function cleanPageRouteRewrites(): Plugin {
  const rewrite = (url?: string) => {
    if (!url) return url
    const [pathOnly, query] = url.split('?')
    const suffix = query ? `?${query}` : ''
    if (pathOnly === '/privacy' || pathOnly === '/privacy/') {
      return '/privacy.html' + suffix
    }
    if (pathOnly === '/terms' || pathOnly === '/terms/') {
      return '/terms.html' + suffix
    }
    if (pathOnly === '/releases' || pathOnly === '/releases/') {
      return '/releases.html' + suffix
    }
    return url
  }

  return {
    name: 'bitchord-clean-page-routes',
    configureServer(server) {
      server.middlewares.use((req, _res, next) => {
        req.url = rewrite(req.url)
        next()
      })
    },
    configurePreviewServer(server) {
      server.middlewares.use((req, _res, next) => {
        req.url = rewrite(req.url)
        next()
      })
    },
  }
}

export default defineConfig({
  plugins: [react(), tailwindcss(), cleanPageRouteRewrites()],
  base: '/',
  build: {
    outDir: 'dist',
    target: 'esnext',
    rollupOptions: {
      input: {
        main: resolve(__dirname, 'index.html'),
        releases: resolve(__dirname, 'releases.html'),
        privacy: resolve(__dirname, 'privacy.html'),
        terms: resolve(__dirname, 'terms.html'),
      },
    },
  },
})
