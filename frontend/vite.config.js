import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { compile } from 'tailwindcss'

const __dirname = path.dirname(fileURLToPath(import.meta.url))

// Windows paths ignore case: a terminal opened in e:\\ and a module id on E:\\ are the same file.
// Comparing them exactly made Tailwind silently produce no CSS.
const samePath = (a, b) => {
  const [x, y] = [path.resolve(a), path.resolve(b)]
  return process.platform === 'win32' ? x.toLowerCase() === y.toLowerCase() : x === y
}

/**
 * Lightweight Vite plugin for Tailwind CSS v4 using the locally installed
 * `tailwindcss` compiler (no external @tailwindcss/vite package required).
 */
function tailwindV4Plugin() {
  const srcRoot = path.resolve(__dirname, 'src')
  const twDir = path.resolve(__dirname, 'node_modules/tailwindcss')
  const indexHtmlPath = path.resolve(__dirname, 'index.html')

  const collectSourceFiles = (dir) => {
    const out = []
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name)
      if (entry.isDirectory()) {
        out.push(...collectSourceFiles(full))
      } else if (/\.(jsx?|tsx?|html)$/.test(entry.name)) {
        out.push(full)
      }
    }
    return out
  }

  const extractCandidates = () => {
    const files = collectSourceFiles(srcRoot)
    if (fs.existsSync(indexHtmlPath)) files.push(indexHtmlPath)
    const candidates = new Set()
    // Match class/utility-like tokens including arbitrary values e.g. z-[1000], w-[375px], bg-white/95
    const tokenRegex = /[^\s"'`<>(){}]+/g
    for (const file of files) {
      const text = fs.readFileSync(file, 'utf8')
      let match
      while ((match = tokenRegex.exec(text)) !== null) {
        candidates.add(match[0])
      }
    }
    return Array.from(candidates)
  }

  return {
    name: 'aurelia-tailwind-v4',
    enforce: 'pre',
    async transform(code, id) {
      const cleanId = id.split('?')[0]
      if (!samePath(cleanId, path.resolve(srcRoot, 'index.css'))) {
        return null
      }
      if (!code.includes('@import "tailwindcss"') && !code.includes("@import 'tailwindcss'")) {
        return null
      }

      const compiled = await compile(code, {
        loadStylesheet: async (sheetId, base) => {
          let resolved
          if (sheetId === 'tailwindcss') {
            resolved = path.join(twDir, 'index.css')
          } else if (sheetId.startsWith('./') || sheetId.startsWith('../')) {
            resolved = path.resolve(base || twDir, sheetId)
          } else {
            resolved = path.join(twDir, sheetId)
          }
          return {
            path: resolved,
            content: fs.readFileSync(resolved, 'utf8'),
            base: path.dirname(resolved),
          }
        },
      })

      const css = compiled.build(extractCandidates())
      return { code: css, map: null }
    },
    handleHotUpdate({ file, server }) {
      if (/\.(jsx?|tsx?|html)$/.test(file) && file.startsWith(srcRoot)) {
        const indexCssMod = server.moduleGraph.getModuleById(
          path.resolve(srcRoot, 'index.css')
        )
        if (indexCssMod) {
          server.moduleGraph.invalidateModule(indexCssMod)
        }
      }
    },
  }
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [tailwindV4Plugin(), react()],
  base: '/',
  server: {
    headers: {
      // Allow Google OAuth popup/One Tap postMessage communication
      'Cross-Origin-Opener-Policy': 'same-origin-allow-popups',
      'Cross-Origin-Embedder-Policy': 'unsafe-none',
    },
  },
})
