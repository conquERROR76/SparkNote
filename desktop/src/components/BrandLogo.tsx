import React from 'react';

interface BrandLogoProps {
  size?: number;
  showWordmark?: boolean;
}

export const BrandLogo: React.FC<BrandLogoProps> = ({ size = 30, showWordmark = true }) => {
  return (
    <div className="brand-logo">
      <svg
        width={size}
        height={size}
        viewBox="0 0 108 108"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
      >
        <g transform="translate(54 54) scale(1.68) translate(-56 -54)">
          {/* Page */}
          <path
            d="M39 28.5H68A5 5 0 0 1 73 33.5V74.5A5 5 0 0 1 68 79.5H39A5 5 0 0 1 34 74.5V33.5A5 5 0 0 1 39 28.5Z"
            stroke="var(--text)"
            strokeWidth="2.8"
            strokeLinejoin="round"
          />
          {/* Lines */}
          <path
            d="M40 46H57M40 55H54M40 64H51"
            stroke="var(--meta)"
            strokeWidth="2.6"
            strokeLinecap="round"
          />
          {/* Gold Spark */}
          <path
            d="M65 48l2.4 13.6 13.6 2.4 -13.6 2.4 -2.4 13.6 -2.4 -13.6 -13.6 -2.4 13.6 -2.4Z"
            fill="var(--accent)"
          />
          <path
            d="M77 42.75l0.9375 5.3125 5.3125 0.9375 -5.3125 0.9375 -0.9375 5.3125 -0.9375 -5.3125 -5.3125 -0.9375 5.3125 -0.9375Z"
            fill="var(--accent)"
          />
        </g>
      </svg>
      {showWordmark && (
        <span className="brand-wordmark">
          SparkNote<span className="brand-dot">.</span>
        </span>
      )}
    </div>
  );
};
