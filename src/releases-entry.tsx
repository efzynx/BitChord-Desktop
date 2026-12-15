import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { MotionConfig } from 'motion/react'
import { ReleasesPage } from './components/ReleasesPage'
import './index.css'

const rootEl = document.getElementById('root')!

createRoot(rootEl).render(
  <StrictMode>
    <MotionConfig reducedMotion="user">
      <ReleasesPage />
    </MotionConfig>
  </StrictMode>
)
