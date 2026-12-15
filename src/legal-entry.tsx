import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { MotionConfig } from 'motion/react'
import { LegalPage } from './components/LegalPage'
import type { LegalPageKind } from './data/legal'
import './index.css'

const rootEl = document.getElementById('root')!
const pageKind: LegalPageKind = rootEl.dataset.page === 'terms' ? 'terms' : 'privacy'

createRoot(rootEl).render(
  <StrictMode>
    <MotionConfig reducedMotion="user">
      <LegalPage page={pageKind} />
    </MotionConfig>
  </StrictMode>
)
