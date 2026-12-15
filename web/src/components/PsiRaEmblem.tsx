interface PsiRaEmblemProps {
  size?: number;
  className?: string;
}

export function PsiRaEmblem({ size = 24, className }: PsiRaEmblemProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 40 40"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-hidden="true"
    >
      <path
        d="M20 3L34 8.5V19.5C34 28.2 27.9 35.1 20 37.5C12.1 35.1 6 28.2 6 19.5V8.5L20 3Z"
        fill="currentColor"
        fillOpacity="0.12"
        stroke="currentColor"
        strokeWidth="2.1"
        strokeLinejoin="round"
      />
      <path
        d="M20 6.5L30.5 10.6V19.2C30.5 26 25.8 31.4 20 33.6C14.2 31.4 9.5 26 9.5 19.2V10.6L20 6.5Z"
        stroke="currentColor"
        strokeOpacity="0.35"
        strokeWidth="1"
        strokeLinejoin="round"
      />
      <path
        d="M20 11.5V28.5"
        stroke="currentColor"
        strokeWidth="2.2"
        strokeLinecap="round"
      />
      <path
        d="M13.5 14.5C13.5 19.2 16.2 21.5 20 21.5C23.8 21.5 26.5 19.2 26.5 14.5"
        stroke="currentColor"
        strokeWidth="2.2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M17.5 28.5H22.5"
        stroke="currentColor"
        strokeWidth="2.1"
        strokeLinecap="round"
      />
    </svg>
  );
}
