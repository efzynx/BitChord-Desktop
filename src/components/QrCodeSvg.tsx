import { useMemo } from 'react'
import QRCode from 'qrcode'

interface QrCodeSvgProps {
  value: string
  label: string
  className?: string
}

export function QrCodeSvg({ value, label, className = '' }: QrCodeSvgProps) {
  const { viewBox, pathData } = useMemo(() => {
    const qr = QRCode.create(value, { errorCorrectionLevel: 'M' })
    const count = qr.modules.size
    const quietZone = 2
    const total = count + quietZone * 2
    const parts: string[] = []

    for (let r = 0; r < count; r++) {
      for (let c = 0; c < count; c++) {
        if (qr.modules.get(r, c)) {
          parts.push(`M${c + quietZone},${r + quietZone}h1v1h-1z`)
        }
      }
    }

    return {
      viewBox: `0 0 ${total} ${total}`,
      pathData: parts.join(''),
    }
  }, [value])

  return (
    <svg
      role="img"
      aria-label={label}
      viewBox={viewBox}
      shapeRendering="crispEdges"
      className={className}
    >
      <rect width="100%" height="100%" fill="#ffffff" rx="2" />
      <path d={pathData} fill="#090a0f" />
    </svg>
  )
}
