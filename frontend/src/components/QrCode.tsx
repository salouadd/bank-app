import { useMemo } from 'react'
import { encode } from 'uqr'

/**
 * QR code en SVG, dessiné à partir de la matrice calculée par uqr (pas de HTML injecté).
 * Toujours noir sur blanc, quel que soit le thème : les lecteurs de QR ont besoin de ce contraste.
 */
export function QrCode({
  value,
  label,
  size = 176,
}: {
  value: string
  label: string
  size?: number
}) {
  const { path, modules } = useMemo(() => {
    const qr = encode(value, { ecc: 'M', border: 4 })
    let d = ''
    qr.data.forEach((row, y) =>
      row.forEach((dark, x) => {
        if (dark) d += `M${x} ${y}h1v1h-1z`
      }),
    )
    return { path: d, modules: qr.size }
  }, [value])

  return (
    <svg
      aria-label={label}
      height={size}
      role="img"
      shapeRendering="crispEdges"
      viewBox={`0 0 ${modules} ${modules}`}
      width={size}
    >
      <rect fill="#ffffff" height={modules} width={modules} />
      <path d={path} fill="#000000" />
    </svg>
  )
}
