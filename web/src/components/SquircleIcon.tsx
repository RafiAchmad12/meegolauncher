import React, { useId } from 'react';
import type { AppIconGlyph } from '../types/meego';

/**
 * Generates an SVG path for the Nokia N9 superellipse squircle:
 * |x/a|^n + |y/b|^n = 1, where n = 4.2
 */
function buildSquirclePath(size: number, inset = 0, n = 4.2, steps = 96): string {
  const half = size / 2;
  const r = half - inset;
  const points: string[] = [];

  for (let i = 0; i < steps; i++) {
    const theta = (i / steps) * Math.PI * 2;
    const cosT = Math.cos(theta);
    const sinT = Math.sin(theta);
    const x = half + r * Math.sign(cosT) * Math.pow(Math.abs(cosT), 2 / n);
    const y = half + r * Math.sign(sinT) * Math.pow(Math.abs(sinT), 2 / n);
    points.push(`${i === 0 ? 'M' : 'L'}${x.toFixed(2)},${y.toFixed(2)}`);
  }

  return `${points.join(' ')} Z`;
}

const SQUIRCLE_PATH_100 = buildSquirclePath(100, 1, 4.2, 96);
const SQUIRCLE_HIGHLIGHT_100 = buildSquirclePath(100, 1.5, 4.2, 96);

interface SquircleIconProps {
  glyph: AppIconGlyph;
  gradient: [string, string];
  size?: number;
  className?: string;
}

function renderGlyph(glyph: AppIconGlyph) {
  switch (glyph) {
    case 'phone':
      return (
        <path
          d="M36 30c2 0 4 1.5 5 4l2 5c.6 1.6.1 3.4-1.2 4.4l-2.6 2a24 24 0 0 0 15.4 15.4l2-2.6c1-1.3 2.8-1.8 4.4-1.2l5 2c2.5 1 4 3 4 5v4c0 3.3-2.7 6-6 6C44.5 74 26 55.5 26 36c0-3.3 2.7-6 6-6h4z"
          fill="#fff"
        />
      );
    case 'messages':
      return (
        <>
          <rect x="25" y="30" width="50" height="34" rx="8" fill="#fff" />
          <path d="M36 63l-5 11 14-11z" fill="#fff" />
          <circle cx="40" cy="47" r="3" fill="rgba(0,0,0,0.45)" />
          <circle cx="50" cy="47" r="3" fill="rgba(0,0,0,0.45)" />
          <circle cx="60" cy="47" r="3" fill="rgba(0,0,0,0.45)" />
        </>
      );
    case 'browser':
      return (
        <>
          <circle cx="50" cy="50" r="22" fill="none" stroke="#fff" strokeWidth="3.5" />
          <ellipse cx="50" cy="50" rx="10" ry="22" fill="none" stroke="#fff" strokeWidth="2.8" />
          <line x1="28" y1="50" x2="72" y2="50" stroke="#fff" strokeWidth="2.8" />
          <line x1="33" y1="38" x2="67" y2="38" stroke="#fff" strokeWidth="2" />
          <line x1="33" y1="62" x2="67" y2="62" stroke="#fff" strokeWidth="2" />
        </>
      );
    case 'camera':
      return (
        <>
          <rect x="26" y="34" width="48" height="36" rx="7" fill="#fff" />
          <path d="M39 34l4-6h14l4 6z" fill="#fff" />
          <circle cx="50" cy="52" r="10" fill="rgba(0,0,0,0.55)" />
          <circle cx="50" cy="52" r="5.5" fill="#0072C6" />
          <circle cx="65" cy="41" r="2.2" fill="rgba(0,0,0,0.45)" />
        </>
      );
    case 'gallery':
      return (
        <>
          <rect x="26" y="30" width="48" height="40" rx="6" fill="#fff" />
          <path d="M30 64l13-16 9 10 7-8 11 14H30z" fill="rgba(0,0,0,0.55)" />
          <circle cx="60" cy="41" r="4.5" fill="#0072C6" />
        </>
      );
    case 'music':
      return (
        <>
          <path
            d="M41 61V34l28-5v27"
            fill="none"
            stroke="#fff"
            strokeWidth="4.5"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          <circle cx="35" cy="63" r="7" fill="#fff" />
          <circle cx="63" cy="58" r="7" fill="#fff" />
        </>
      );
    case 'maps':
      return (
        <>
          <path
            d="M50 25c-10.5 0-19 8.5-19 19 0 14 19 31 19 31s19-17 19-31c0-10.5-8.5-19-19-19z"
            fill="#fff"
          />
          <circle cx="50" cy="44" r="7" fill="#0072C6" />
        </>
      );
    case 'mail':
      return (
        <>
          <rect x="25" y="33" width="50" height="34" rx="5" fill="#fff" />
          <path
            d="M27 36l23 17 23-17"
            fill="none"
            stroke="rgba(0,0,0,0.55)"
            strokeWidth="3.5"
            strokeLinecap="round"
          />
        </>
      );
    case 'calendar':
      return (
        <>
          <rect x="27" y="30" width="46" height="42" rx="6" fill="#fff" />
          <rect x="27" y="30" width="46" height="12" rx="4" fill="rgba(0,0,0,0.35)" />
          <text
            x="50"
            y="62"
            textAnchor="middle"
            fontSize="21"
            fontWeight="600"
            fill="rgba(0,0,0,0.75)"
            fontFamily="Inter, Roboto, sans-serif"
          >
            13
          </text>
        </>
      );
    case 'clock':
      return (
        <>
          <circle cx="50" cy="50" r="22" fill="none" stroke="#fff" strokeWidth="3.8" />
          <path d="M50 36v14l9 6" fill="none" stroke="#fff" strokeWidth="3.8" strokeLinecap="round" />
        </>
      );
    case 'settings':
      return (
        <>
          <circle cx="50" cy="50" r="9" fill="none" stroke="#fff" strokeWidth="4.2" />
          <path
            d="M50 27v6M50 67v6M27 50h6M67 50h6M33.7 33.7l4.3 4.3M62 62l4.3 4.3M66.3 33.7L62 38M38 62l-4.3 4.3"
            stroke="#fff"
            strokeWidth="4.2"
            strokeLinecap="round"
          />
        </>
      );
    case 'terminal':
      return (
        <>
          <rect x="25" y="30" width="50" height="40" rx="6" fill="rgba(0,0,0,0.45)" stroke="#fff" strokeWidth="3" />
          <path d="M34 43l8 7-8 7" fill="none" stroke="#fff" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round" />
          <line x1="47" y1="57" x2="62" y2="57" stroke="#0072C6" strokeWidth="3.5" strokeLinecap="round" />
        </>
      );
    case 'store':
      return (
        <>
          <path d="M31 40h38l-3 31H34l-3-31z" fill="#fff" />
          <path d="M40 40v-4a10 10 0 0 1 20 0v4" fill="none" stroke="#fff" strokeWidth="3.8" />
          <path d="M50 47v15M43 55l7 7 7-7" fill="none" stroke="#0072C6" strokeWidth="3.2" strokeLinecap="round" strokeLinejoin="round" />
        </>
      );
    case 'notes':
      return (
        <>
          <rect x="29" y="28" width="42" height="44" rx="5" fill="#fff" />
          <line x1="37" y1="40" x2="63" y2="40" stroke="rgba(0,0,0,0.5)" strokeWidth="3" strokeLinecap="round" />
          <line x1="37" y1="50" x2="63" y2="50" stroke="rgba(0,0,0,0.5)" strokeWidth="3" strokeLinecap="round" />
          <line x1="37" y1="60" x2="54" y2="60" stroke="rgba(0,0,0,0.5)" strokeWidth="3" strokeLinecap="round" />
        </>
      );
    case 'calculator':
      return (
        <>
          <rect x="29" y="27" width="42" height="46" rx="6" fill="#fff" />
          <rect x="35" y="33" width="30" height="10" rx="2" fill="rgba(0,0,0,0.55)" />
          <circle cx="39" cy="52" r="3" fill="rgba(0,0,0,0.55)" />
          <circle cx="50" cy="52" r="3" fill="rgba(0,0,0,0.55)" />
          <circle cx="61" cy="52" r="3" fill="#0072C6" />
          <circle cx="39" cy="63" r="3" fill="rgba(0,0,0,0.55)" />
          <circle cx="50" cy="63" r="3" fill="rgba(0,0,0,0.55)" />
          <circle cx="61" cy="63" r="3" fill="#0072C6" />
        </>
      );
    case 'weather':
      return (
        <>
          <circle cx="43" cy="42" r="9" fill="#FFD54F" />
          <path
            d="M36 63h27a8 8 0 0 0 1-15.9A11 11 0 0 0 42.5 45a9 9 0 0 0-6.5 18z"
            fill="#fff"
          />
        </>
      );
  }
}

export const SquircleIcon: React.FC<SquircleIconProps> = ({
  glyph,
  gradient,
  size = 60,
  className = '',
}) => {
  const uid = useId().replace(/:/g, '');
  const clipId = `sq-clip-${uid}`;
  const bgGradId = `sq-bg-${uid}`;
  const specGradId = `sq-spec-${uid}`;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 100 100"
      className={`meego-squircle ${className}`}
      aria-hidden="true"
    >
      <defs>
        <clipPath id={clipId}>
          <path d={SQUIRCLE_PATH_100} />
        </clipPath>
        <linearGradient id={bgGradId} x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor={gradient[0]} />
          <stop offset="100%" stopColor={gradient[1]} />
        </linearGradient>
        <linearGradient id={specGradId} x1="0%" y1="0%" x2="0%" y2="100%">
          <stop offset="0%" stopColor="#33FFFFFF" />
          <stop offset="45%" stopColor="#00FFFFFF" />
          <stop offset="100%" stopColor="#00FFFFFF" />
        </linearGradient>
      </defs>

      <g clipPath={`url(#${clipId})`}>
        {/* Background fill */}
        <rect x="0" y="0" width="100" height="100" fill={`url(#${bgGradId})`} />
        {/* 1.15x foreground artwork scale to eliminate padding rings */}
        <g transform="translate(50 50) scale(1.15) translate(-50 -50)">
          {renderGlyph(glyph)}
        </g>
      </g>

      {/* Subtle 1px top-edge specular inner highlight */}
      <path
        d={SQUIRCLE_HIGHLIGHT_100}
        fill="none"
        stroke={`url(#${specGradId})`}
        strokeWidth="1.5"
      />
    </svg>
  );
};
